package com.app.demo.auth.application;

import com.app.demo.auth.config.AuthProperties;
import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.BiometricKey;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.DeviceState;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 로그인 최종 성공 처리: [DB 한 트랜잭션] 오류 횟수 초기화 → 마지막 로그인 시각 → 기기 등록/갱신
 * → Access-Token 발급 → 로그인 세션(Redis) 교체 + 세션 정보. Redis 세션은 DB 커밋이 끝난 뒤에 바꾼다
 * (DB 가 롤백됐는데 새 토큰이 살아 있는 상태를 만들지 않는다).
 * 2단계 인증(OTP·생체) 또는 비밀번호 변경을 거쳐 기기를 등록할 때 기기 비밀키를 새로 발급해 응답으로 한 번만 내려주고, DB 에는 해시만 저장한다.
 */
@Component
@RequiredArgsConstructor
class LoginCompletion {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int DEVICE_SECRET_BYTES = 32;

	/**
	 * 두 계정이 같은 기기 ID 로 동시에 로그인을 완료하면 user_info.device_id UNIQUE 에 걸리거나(DuplicateKeyException)
	 * 교착(MySQL 1213)이 날 수 있다. 상대 트랜잭션이 끝난 뒤 트랜잭션 전체를 한 번만 다시 실행하면
	 * registerDevice ① 이 상대 행의 기기를 비우고 저장된다. 다시 실패하면 원래 예외 그대로(500) 올린다.
	 * <p>교착은 PessimisticLockingFailureException 계열로 번역된다(1213 → 폐기 예정인 DeadlockLoserDataAccessException,
	 * SQLState 40001 → PessimisticLockingFailureException). 잠금 대기 시간 초과(1205·3572 → CannotAcquireLockException)는
	 * 이미 오래 기다린 뒤라 다시 기다리지 않도록 제외한다.
	 */
	private static final RetryTemplate DEVICE_CONFLICT_RETRY = new RetryTemplate(RetryPolicy.builder()
			.includes(DuplicateKeyException.class, PessimisticLockingFailureException.class)
			.excludes(CannotAcquireLockException.class)
			.maxRetries(1)
			.delay(Duration.ofMillis(50))
			.build());

	private final AccountLockService accountLock;
	private final UserInfoRepository infos;
	private final TokenProvider tokens;
	private final AuthProperties authProps;
	private final SessionService sessions;
	private final TransactionTemplate transactions;
	private final Clock clock;

	/**
	 * 2단계 인증(OTP·생체) 또는 비밀번호 변경 단계를 거쳐 완료. 이 시점에 기기가 등록되므로 deviceState 는 MATCH 이고
	 * 새 기기 비밀키를 발급한다(로그인마다 회전, 같은 기기면 생체 키는 유지).
	 */
	LoginStep.Completed completeVerified(User user, DeviceInfo device) {
		String deviceSecret = newDeviceSecret();
		String accessToken = finish(user, device, Sha256.hex(deviceSecret));
		SessionResult session = session(user, user.getLoginTypeCode(), DeviceState.MATCH, deviceSecret);
		return new LoginStep.Completed(session, accessToken);
	}

	private String finish(User user, DeviceInfo device, String deviceSecretHash) {
		recordLogin(user.getUserId(), device, deviceSecretHash);
		String deviceIdHash = Sha256.hex(device.getDeviceId());
		Instant authTime = clock.instant(); // 2단계 인증 완료 시각(OIDC auth_time). recent-auth 판정 기준
		AccessToken token = tokens.createAccessToken(user.getUserId(), user.getUserType(), deviceIdHash, authTime);
		sessions.start(user.getUserId(), token, deviceIdHash); // 기존 세션(다른 기기 토큰) 교체
		return token.getValue();
	}

	/**
	 * 로그인 성공 기록(DB). 세 UPDATE 가 함께 반영되거나 함께 취소된다(기기 ID 경합이면 트랜잭션 밖에서 한 번 재시도).
	 * 그 사이 다른 요청으로 계정이 잠겼으면 잠금을 풀지 않고 400 ACCOUNT_LOCKED 로 전부 취소한다(토큰·세션도 만들지 않음).
	 */
	private void recordLogin(String userId, DeviceInfo device, String deviceSecretHash) {
		LocalDateTime now = LocalDateTime.now(clock);
		DEVICE_CONFLICT_RETRY.invoke(() -> transactions.executeWithoutResult(_ -> {
			accountLock.clearFailCount(userId);
			infos.markLogin(userId, now);
			infos.registerDevice(userId, device, deviceSecretHash);
		}));
	}

	/** 로그인 완료 응답용 세션 정보. 만료된 비밀번호는 완료 전에 변경을 강제하므로 passwordChangeRequired 는 보통 false 다. */
	private SessionResult session(User user, @Nullable Integer loginType, DeviceState state, String deviceSecret) {
		boolean required = user.isPasswordExpired(LocalDateTime.now(clock), authProps.passwordExpireDays());
		Optional<UserInfo> info = infos.find(user.getUserId()); // 기기 등록 반영 뒤에 읽는다(다른 기기로 바뀌었으면 생체 키는 이미 비워짐)
		boolean biometricEnrolled = info.map(UserInfo::hasBiometricKey).orElse(false);
		String biometricKeyId = info.map(UserInfo::getBioKeyId).map(BiometricKey::shortId).orElse(null);
		return SessionResult.with()
				.userId(user.getUserId())
				.loginType(loginType)
				.userType(user.getUserType())
				.deviceState(state)
				.passwordChangeRequired(required)
				.passwordChangedAt(user.getLastChangePw())
				.deviceSecret(deviceSecret)
				.biometricEnrolled(biometricEnrolled)
				.biometricKeyId(biometricKeyId)
				.create();
	}

	/** 256bit 난수 → base64url(패딩 없음) */
	private static String newDeviceSecret() {
		byte[] bytes = new byte[DEVICE_SECRET_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
