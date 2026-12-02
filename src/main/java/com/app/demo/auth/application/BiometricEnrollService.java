package com.app.demo.auth.application;

import com.app.demo.auth.domain.BiometricChallenge;
import com.app.demo.auth.domain.BiometricKey;
import com.app.demo.auth.domain.BiometricPurpose;
import com.app.demo.auth.domain.BiometricSignatureVerifier;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.exception.CommonErrorCode;
import com.app.demo.global.exception.ErrorCode;
import com.app.demo.global.security.AuthUser;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.LoginType;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.domain.UserInfoRepository.BiometricKeyRecord;
import com.app.demo.user.domain.UserRepository;
import com.app.demo.user.domain.policy.DevicePolicy;
import com.app.demo.user.exception.UserErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 생체 로그인 키 등록·해제 (Bearer 필요). 대상은 로그인 유형 MESSAGE 이고 OTP 로 등록된 기기(기기 비밀키 보유)뿐이다(TOTP 제외).
 * 비밀번호 재확인은 하지 않는다(사용자 결정). 대신 등록 챌린지를 이 세션·이 기기에 묶고, 기기 비밀키와 새 키의 서명을 확인한 뒤
 * 조건부 UPDATE 한 문장으로 저장해 그 사이 기기가 바뀌었으면 저장하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class BiometricEnrollService {

	private final UserRepository users;
	private final UserInfoRepository infos;
	private final BiometricChallengeService challenges;
	private final BiometricSignatureVerifier signatures;
	private final Clock clock;

	/** 등록 챌린지 발급. 이 세션(jti)·이 기기(토큰의 기기 해시)에서만 쓸 수 있다 */
	public BiometricChallengeResult issueEnrollChallenge(AuthUser auth) {
		String deviceIdHash = tokenDeviceIdHash(auth);
		return challenges.issue(BiometricPurpose.ENROLL, deviceIdHash, auth.getUserId(), auth.getJti());
	}

	/**
	 * 생체 키를 등록(재등록은 덮어씀)하고 키 ID 를 돌려준다.
	 * 400 BIOMETRIC_CHALLENGE_INVALID / DEVICE_NOT_FOUND / DEVICE_NOT_VERIFIED / UNSUPPORTED_LOGIN_TYPE / BIOMETRIC_KEY_INVALID
	 */
	public String enroll(AuthUser auth, BiometricEnrollCommand cmd) {
		// ── [1단계] 챌린지: 이 세션·이 기기에서 받은 등록 챌린지(일회용, 먼저 소진) ──
		String tokenDeviceIdHash = tokenDeviceIdHash(auth);
		BiometricChallenge challenge = challenges.consume(cmd.getChallengeId())
				.filter(c -> isEnrollChallengeOf(c, auth, tokenDeviceIdHash))
				.orElseThrow(() -> new BusinessException(AuthErrorCode.BIOMETRIC_CHALLENGE_INVALID));

		// ── [2단계] 기기: 토큰의 기기 = 등록 기기 + 기기 비밀키 ──
		UserInfo info = infos.find(auth.getUserId()).orElseThrow(() -> new BusinessException(UserErrorCode.DEVICE_NOT_FOUND));
		Optional<ErrorCode> deviceRejection = DevicePolicy.checkRegisteredDevice(tokenDeviceIdHash, info, cmd.getDeviceSecret());
		if (deviceRejection.isPresent()) {
			throw new BusinessException(deviceRejection.orElseThrow());
		}
		String deviceId = Objects.requireNonNull(info.getDeviceId()); // checkRegisteredDevice 가 등록 기기 없음을 거절했다

		// ── [3단계] 계정: 로그인 유형 MESSAGE 만(TOTP 는 매번 OTP 라 생체 로그인 대상이 아님) ──
		User user = users.findById(auth.getUserId()).orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		if (user.loginType().filter(type -> type == LoginType.MESSAGE).isEmpty()) {
			throw new BusinessException(AuthErrorCode.UNSUPPORTED_LOGIN_TYPE);
		}

		// ── [4단계] 키: P-256 공개키 + 그 키로 챌린지 클레임을 JWS(ES256) 서명했는지(키 보유 증명) ──
		BiometricKey key = BiometricKey.parse(cmd.getPublicKey());
		if (!signatures.verifies(key, cmd.getJws(), challenges.claimsOf(challenge))) {
			throw new BusinessException(AuthErrorCode.BIOMETRIC_KEY_INVALID);
		}

		// ── [5단계] 저장: 확인한 기기·비밀키·로그인 유형이 그대로일 때만(조건부 UPDATE 한 문장) ──
		BiometricKeyRecord record = new BiometricKeyRecord(key.keyId(), key.encodedBase64Url(), cmd.getPlatform());
		String deviceSecretHash = Sha256.hex(cmd.getDeviceSecret());
		if (!infos.enrollBiometric(auth.getUserId(), deviceId, deviceSecretHash, record, LocalDateTime.now(clock))) {
			throw new BusinessException(UserErrorCode.DEVICE_NOT_FOUND); // 확인한 뒤 기기가 바뀌었거나 비밀키가 다시 발급됨
		}
		return record.keyId();
	}

	/** 생체 키 해제(이미 없어도 성공) */
	public void delete(AuthUser auth) {
		infos.clearBiometric(auth.getUserId());
	}

	/** 토큰에 실린 기기 ID 해시. 기기 없이 발급된 토큰이면 400 DEVICE_REQUIRED */
	private static String tokenDeviceIdHash(AuthUser auth) {
		String deviceIdHash = auth.getDeviceIdHash();
		if (deviceIdHash == null) {
			throw new BusinessException(UserErrorCode.DEVICE_NOT_IN_TOKEN);
		}
		return deviceIdHash;
	}

	/** 등록 용도이고 이 사용자·이 세션·이 기기에서 발급한 챌린지인지 */
	private static boolean isEnrollChallengeOf(BiometricChallenge c, AuthUser auth, String tokenDeviceIdHash) {
		return c.purpose() == BiometricPurpose.ENROLL
				&& auth.getUserId().equals(c.userId())
				&& auth.getJti().equals(c.sessionJti())
				&& tokenDeviceIdHash.equals(c.deviceIdHash());
	}
}
