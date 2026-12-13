package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.biometric.BiometricSignatureVerifier;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.BiometricChallenge;
import com.korpay.merchant.auth.domain.model.BiometricKey;
import com.korpay.merchant.auth.domain.model.BiometricPurpose;
import com.korpay.merchant.auth.domain.model.BiometricSigningClaims;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordChangeReason;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 로그인 2단계 – 생체 인증(OTP 대신). 비밀번호는 1단계에서 이미 확인했고, 기기 보안 영역의 키가 생체 확인 뒤에만 챌린지를 서명한다.
 * 생체 챌린지는 이 로그인 시도(MFA jti)·사용자·기기에 묶여 있고, 성공하면 MFA 챌린지도 소진돼 같은 challengeToken 으로 OTP 를 다시 쓸 수 없다(반대도 같다).
 * <ul>
 *   <li>challengeToken 오류는 OTP 와 같다(401 CHALLENGE_EXPIRED, 잠금·정지는 400).</li>
 *   <li>그 밖의 실패(생체 챌린지·기기 비밀키·미등록·서명·클레임 불일치)는 구분 없이 401 BIOMETRIC_INVALID 다. 앱은 같은 challengeToken 으로 OTP 를 쓸 수 있다.</li>
 *   <li>서명·클레임 불일치만 비밀번호·OTP 와 같은 실패 횟수에 합산하고(한도 도달 시 400 ACCOUNT_LOCKED), 성공하면 0 으로 되돌린다. 실패해도 생체 등록은 지우지 않는다.</li>
 *   <li>완료하면 OTP 와 같이 기기 비밀키(deviceSecret)를 새로 발급해 응답으로 내린다(생체 키는 같은 기기라 유지).</li>
 *   <li>응답은 하나로 합치지만 감사 로그에는 내부 사유({@link Failure})와 키 ID 앞 8자를 남긴다(서명 불일치 = 의심 신호를 검색할 수 있게).</li>
 * </ul>
 * 실패 흐름을 트랜잭션으로 묶지 않는다(성공 기록은 LoginCompletion 이 한 트랜잭션으로 묶는다).
 */
@Service
@RequiredArgsConstructor
public class BiometricVerifyService {

	private final UserInfoRepository infos;
	private final AccountLockService accountLock;
	private final ChallengeService challenges;
	private final BiometricChallengeService biometricChallenges;
	private final BiometricSignatureVerifier signatures;
	private final LoginCompletion completion;
	private final PasswordChangePolicy passwordChangePolicy;
	private final Clock clock;

	public LoginStep verify(BiometricVerifyCommand cmd) {
		// ── [1단계] 챌린지: 서명·만료 → 잠금·이용 가능 → 최신 jti (OTP 와 같은 규칙) ──
		Challenge ch = challenges.loadMfa(cmd.getChallengeToken());
		User user = ch.getUser();
		DeviceInfo device = ch.getClaims().getDevice();

		// ── [2단계] 생체 챌린지: 이 로그인 시도·사용자·기기에 발급된 것(일회용, 먼저 소진) ──
		BiometricChallenge challenge = biometricChallenges.consume(cmd.getChallengeId())
				.filter(c -> isLoginChallengeOf(c, ch))
				.orElseThrow(() -> invalid(Failure.CHALLENGE_MISMATCH));

		// ── [3단계] 기기·계정: 기기 비밀키 → 로그인 유형 MESSAGE → 생체 키 등록 ──
		UserInfo info = ch.getInfo();
		if (!info.isTrustedDevice(device.getDeviceId(), cmd.getDeviceSecret())) {
			throw invalid(Failure.DEVICE_SECRET_MISMATCH);
		}
		if (!user.usesMessageLogin()) {
			throw invalid(Failure.LOGIN_TYPE);
		}
		String publicKey = info.getBioPublicKey();
		if (publicKey == null) {
			throw invalid(Failure.NOT_ENROLLED);
		}

		// ── [4단계] 서명: 저장된 공개키 + 서버가 다시 만든 클레임(예약 → 비교 → 성공 시 환불) ──
		BiometricKey key = BiometricKey.parse(publicKey);
		AuthAuditContext.biometricKey(BiometricKey.shortId(key.keyId()), null);
		BiometricSigningClaims expected = biometricChallenges.claimsOf(challenge);
		accountLock.verifySecret(user.getUserId(), () -> signatureMatches(key, cmd.getJws(), expected), _ -> invalid(Failure.SIGNATURE_INVALID));

		// ── [5단계] 키 재확인: 검증에 쓴 키가 아직 이 기기에 등록돼 있을 때만 사용 기록(조건부 UPDATE) → MFA 챌린지 소진 ──
		// 키는 챌린지 확인 시점에 읽었으므로 그 사이 해제(DELETE)·기기 변경·재등록이 있었으면 여기서 거절한다.
		// 실패 횟수에는 합산하지 않고(서명은 맞았다) MFA 챌린지도 남겨 OTP 로 이어갈 수 있다.
		// 비밀번호 변경이 필요한 경우에도 생체로 2단계를 통과했으므로 사용 시각을 기록한다.
		String deviceSecretHash = Sha256.hex(cmd.getDeviceSecret());
		if (!infos.markBiometricUsed(user.getUserId(), device.getDeviceId(), deviceSecretHash, key.keyId(), LocalDateTime.now(clock))) {
			throw invalid(Failure.KEY_CHANGED);
		}
		challenges.consume(ch);

		// ── [6단계] 완료: 비밀번호 변경 필요 → 로그인 완료(실패 횟수 0, 세션 교체, 기기 비밀키 새로 발급) ──
		// OTP 와 같다: 비밀번호 변경이 필요하면 기기 비밀키는 password/temp 완료 때 새로 발급하고, 그 전까지는 지금 값이 유효하다.
		Optional<PasswordChangeReason> changeReason = passwordChangePolicy.reasonFor(user);
		if (changeReason.isPresent()) {
			PasswordChangeChallenge pwc = challenges.issuePasswordChange(user.getUserId(), device, changeReason.get());
			return new LoginStep.PasswordChangeRequired(pwc);
		}
		return completion.completeVerified(user, device);
	}

	/** 서명·클레임 검증. 불일치면 감사 사유를 남긴다(잠금 순간 400 ACCOUNT_LOCKED 줄에도 남도록 비교 직후에 기록) */
	private boolean signatureMatches(BiometricKey key, String jws, BiometricSigningClaims expected) {
		boolean matches = signatures.verifies(key, jws, expected);
		if (!matches) {
			AuthAuditContext.reason(Failure.SIGNATURE_INVALID.name());
		}
		return matches;
	}

	/** 로그인 용도이고 이 사용자·이 로그인 시도(MFA jti)·이 기기에서 발급한 생체 챌린지인지 */
	private static boolean isLoginChallengeOf(BiometricChallenge c, Challenge ch) {
		String deviceIdHash = Sha256.hex(ch.getClaims().getDevice().getDeviceId());
		return c.getPurpose() == BiometricPurpose.LOGIN
				&& ch.getUser().getUserId().equals(c.getUserId())
				&& ch.getClaims().getJti().equals(c.getSessionJti())
				&& deviceIdHash.equals(c.getDeviceIdHash());
	}

	/** 생체 인증 실패의 공통 응답(응답은 사유를 구분하지 않고, 감사 로그에만 사유를 남긴다) */
	private static BusinessException invalid(Failure failure) {
		AuthAuditContext.reason(failure.name());
		return new BusinessException(AuthErrorCode.BIOMETRIC_INVALID);
	}

	/** 감사 로그 reason 값. SIGNATURE_INVALID 만 실패 횟수에 합산되는 의심 신호다 */
	private enum Failure {
		/** 생체 챌린지 없음·만료·재사용·다른 시도/사용자/기기 것 */
		CHALLENGE_MISMATCH,
		/** 기기 비밀키 불일치(등록 기기가 아님) */
		DEVICE_SECRET_MISMATCH,
		/** 로그인 유형이 MESSAGE 가 아님(TOTP) */
		LOGIN_TYPE,
		/** 생체 키 미등록 */
		NOT_ENROLLED,
		/** 서명·클레임 불일치 */
		SIGNATURE_INVALID,
		/** 서명은 맞지만 그 사이 키가 해제·교체됐거나 기기가 바뀜 */
		KEY_CHANGED
	}
}
