package com.app.demo.auth.application;

import com.app.demo.auth.domain.BiometricChallenge;
import com.app.demo.auth.domain.BiometricKey;
import com.app.demo.auth.domain.BiometricPurpose;
import com.app.demo.auth.domain.BiometricSignatureVerifier;
import com.app.demo.auth.domain.BiometricSigningClaims;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.DeviceState;
import com.app.demo.user.domain.LoginType;
import com.app.demo.user.domain.PasswordChangeReason;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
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
				.orElseThrow(BiometricVerifyService::invalid);

		// ── [3단계] 기기·계정: 기기 비밀키 → 로그인 유형 MESSAGE → 생체 키 등록 ──
		UserInfo info = ch.getInfo();
		if (!info.isTrustedDevice(device.getDeviceId(), cmd.getDeviceSecret())) {
			throw invalid();
		}
		LoginType type = user.loginType().filter(t -> t == LoginType.MESSAGE).orElseThrow(BiometricVerifyService::invalid);
		String publicKey = info.getBioPublicKey();
		if (publicKey == null) {
			throw invalid();
		}

		// ── [4단계] 서명: 저장된 공개키 + 서버가 다시 만든 클레임(예약 → 비교 → 성공 시 환불) → MFA 챌린지 소진 ──
		BiometricKey key = BiometricKey.parse(publicKey);
		BiometricSigningClaims expected = biometricChallenges.claimsOf(challenge);
		accountLock.verifySecret(user.getUserId(), () -> signatures.verifies(key, cmd.getJws(), expected), _ -> invalid());
		challenges.consume(ch);

		// ── [5단계] 완료: 비밀번호 변경 필요 → 로그인 완료(실패 횟수 0, 세션 교체, 기기 비밀키 유지) ──
		Optional<PasswordChangeReason> changeReason = passwordChangePolicy.reasonFor(user);
		if (changeReason.isPresent()) {
			PasswordChangeChallenge pwc = challenges.issuePasswordChange(user.getUserId(), device, changeReason.get());
			return new LoginStep.PasswordChangeRequired(pwc);
		}
		LoginStep.Completed completed = completion.complete(user, type.getCode(), device, DeviceState.MATCH);
		infos.markBiometricUsed(user.getUserId(), LocalDateTime.now(clock));
		return completed;
	}

	/** 로그인 용도이고 이 사용자·이 로그인 시도(MFA jti)·이 기기에서 발급한 생체 챌린지인지 */
	private static boolean isLoginChallengeOf(BiometricChallenge c, Challenge ch) {
		String deviceIdHash = Sha256.hex(ch.getClaims().getDevice().getDeviceId());
		return c.purpose() == BiometricPurpose.LOGIN
				&& ch.getUser().getUserId().equals(c.userId())
				&& ch.getClaims().getJti().equals(c.sessionJti())
				&& deviceIdHash.equals(c.deviceIdHash());
	}

	/** 생체 인증 실패의 공통 응답(사유를 구분하지 않는다) */
	private static BusinessException invalid() {
		return new BusinessException(AuthErrorCode.BIOMETRIC_INVALID);
	}
}
