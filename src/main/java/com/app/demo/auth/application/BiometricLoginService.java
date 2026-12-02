package com.app.demo.auth.application;

import com.app.demo.auth.domain.BiometricChallenge;
import com.app.demo.auth.domain.BiometricKey;
import com.app.demo.auth.domain.BiometricPurpose;
import com.app.demo.auth.domain.BiometricSignatureVerifier;
import com.app.demo.auth.domain.BiometricSigningClaims;
import com.app.demo.auth.domain.IdMasking;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.security.AuthAuditContext;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.DeviceState;
import com.app.demo.user.domain.LoginType;
import com.app.demo.user.domain.PasswordChangeReason;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.domain.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 생체(기기 키 서명) 로그인. 지문·얼굴은 기기 밖으로 나오지 않고, 기기 보안 영역의 키가 생체 확인 뒤에만 챌린지를 서명한다.
 * 서버는 등록 기기 + 기기 비밀키 + 그 기기에 등록된 공개키의 서명을 확인한다(비밀번호·OTP 없이 로그인 완료).
 * <ul>
 *   <li>실패(미등록·기기 없음·기기 비밀키·서명·챌린지 불일치)는 구분 없이 같은 401 BIOMETRIC_INVALID 다(기기 ID 만으로 등록 여부를 알 수 없게).</li>
 *   <li>기기 ID + 기기 비밀키가 맞기 전의 실패는 횟수에 합산하지 않는다(기기 ID 만으로 남의 계정을 잠그지 못하게).
 *       맞은 뒤의 서명 실패는 비밀번호·OTP 와 같은 실패 횟수에 합산해(사용자 결정) 한도에 도달하면 400 ACCOUNT_LOCKED(세션 삭제)다.</li>
 *   <li>잠긴 계정은 서명을 비교하지 않고 400 ACCOUNT_LOCKED, 성공하면 실패 횟수를 0 으로 되돌린다(로그인 완료 기록).</li>
 * </ul>
 * 실패 흐름을 트랜잭션으로 묶지 않는다(성공 기록은 LoginCompletion 이 한 트랜잭션으로 묶는다).
 */
@Service
@RequiredArgsConstructor
public class BiometricLoginService {

	private final UserRepository users;
	private final UserInfoRepository infos;
	private final AccountLockService accountLock;
	private final BiometricChallengeService challenges;
	private final BiometricSignatureVerifier signatures;
	private final ChallengeService passwordChallenges;
	private final LoginCompletion completion;
	private final PasswordChangePolicy passwordChangePolicy;
	private final DeviceIntegrityService integrity;
	private final Clock clock;

	/** 로그인 챌린지 발급. 등록 여부와 관계없이 항상 발급한다(발급 응답으로 등록 여부를 알 수 없게) */
	public BiometricChallengeResult issueLoginChallenge(DeviceInfo device) {
		String deviceIdHash = Sha256.hex(device.getDeviceId());
		AuthAuditContext.subject("-", deviceIdHash);
		return challenges.issue(BiometricPurpose.LOGIN, deviceIdHash, null, null);
	}

	/** 서명이 맞으면 로그인 완료(임시·만료 비밀번호면 PASSWORD_CHANGE_REQUIRED). 실패는 401 BIOMETRIC_INVALID */
	public LoginStep login(BiometricLoginCommand cmd) {
		DeviceInfo device = cmd.getDevice();
		String deviceIdHash = Sha256.hex(device.getDeviceId());
		AuthAuditContext.subject("-", deviceIdHash);

		// ── [0단계] 기기 무결성: 일반 로그인과 같은 훅(모드 설정을 따른다) ──
		integrity.check(device, cmd.getIntegrity());

		// ── [1단계] 챌린지: 이 기기가 받은 로그인 챌린지(일회용, 먼저 소진) ──
		BiometricChallenge challenge = challenges.consume(cmd.getChallengeId())
				.filter(c -> c.purpose() == BiometricPurpose.LOGIN && deviceIdHash.equals(c.deviceIdHash()))
				.orElseThrow(BiometricLoginService::invalid);

		// ── [2단계] 기기: 이 기기가 등록된 계정 + 기기 비밀키(기기 ID 는 비밀이 아니므로 비밀키까지 맞아야 계정 상태를 알려 준다) ──
		User user = deviceOwner(device.getDeviceId()).orElseThrow(BiometricLoginService::invalid);
		AuthAuditContext.subject(IdMasking.mask(user.getUserId()), deviceIdHash);
		UserInfo info = infos.find(user.getUserId()).orElseThrow(BiometricLoginService::invalid);
		if (!info.isTrustedDevice(device.getDeviceId(), cmd.getDeviceSecret())) {
			throw invalid();
		}

		// ── [3단계] 계정: 잠금(서명 비교 전) → 이용 가능 → 로그인 유형 MESSAGE ──
		accountLock.checkLocked(user);
		accountLock.checkUsable(user);
		LoginType type = user.loginType().filter(t -> t == LoginType.MESSAGE).orElseThrow(BiometricLoginService::invalid);

		// ── [4단계] 서명: 이 기기에 등록된 공개키로 JWS 를 확인하고 클레임을 서버가 저장한 챌린지와 비교(예약 → 비교 → 성공 시 환불, 5회 합산 잠금) ──
		String publicKey = info.getBioPublicKey();
		if (publicKey == null) {
			throw invalid(); // 미등록: 서명을 비교할 키가 없으므로 횟수에 합산하지 않는다
		}
		BiometricKey key = BiometricKey.parse(publicKey);
		BiometricSigningClaims expected = challenges.claimsOf(challenge);
		accountLock.verifySecret(user.getUserId(), () -> signatures.verifies(key, cmd.getJws(), expected), _ -> invalid());

		// ── [5단계] 완료: 비밀번호 변경 필요 → 로그인 완료(실패 횟수 0, 세션 교체) ──
		Optional<PasswordChangeReason> changeReason = passwordChangePolicy.reasonFor(user);
		if (changeReason.isPresent()) {
			PasswordChangeChallenge pwc = passwordChallenges.issuePasswordChange(user.getUserId(), device, changeReason.get());
			return new LoginStep.PasswordChangeRequired(pwc);
		}
		LoginStep.Completed completed = completion.complete(user, type.getCode(), device, DeviceState.MATCH);
		infos.markBiometricUsed(user.getUserId(), LocalDateTime.now(clock));
		return completed;
	}

	/** 이 기기가 등록된 사용자. 등록된 계정이 없거나 계정이 없으면 empty */
	private Optional<User> deviceOwner(String deviceId) {
		return Optional.ofNullable(infos.findUserIdByDeviceId(deviceId)).flatMap(users::findById);
	}

	/** 생체 로그인 실패의 공통 응답(사유를 구분하지 않는다) */
	private static BusinessException invalid() {
		return new BusinessException(AuthErrorCode.BIOMETRIC_INVALID);
	}
}
