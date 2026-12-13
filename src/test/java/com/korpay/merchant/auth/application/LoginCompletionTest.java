package com.korpay.merchant.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.auth.api.dto.AuthSessionResponse;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.DeviceState;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/** 로그인 완료: DB 기록(한 트랜잭션) → 토큰 발급 → 세션 교체. 완료(OTP·생체·비밀번호 변경)마다 새 기기 비밀키를 발급한다. */
class LoginCompletionTest {

	private static final String USER_ID = "unit_user";
	private static final DeviceInfo DEVICE = DeviceInfo.of("device-1", "ANDROID", null, null, null);
	private static final String ANALYTICS_ID = "00000000-0000-4000-8000-000000000003";
	private static final String UUID_V4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

	private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final AccountLockService accountLock = mock(AccountLockService.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final TokenProvider tokens = mock(TokenProvider.class);
	private final SessionService sessions = mock(SessionService.class);
	private final CountingTransactionManager txManager = new CountingTransactionManager();
	private final LoginCompletion completion = new LoginCompletion(accountLock, infos, tokens, new AuthProperties(5, 90, 15, 300),
			sessions, new TransactionTemplate(txManager), clock);

	private final User user = User.with().userId(USER_ID).loginTypeCode(1).userType(1).oldPasswords(List.of())
			.useType(UseType.ACTIVE).create();
	private final AccessToken token = AccessToken.with().value("access").jti("jti").expiresAt(Instant.parse("2026-11-30T00:00:00Z")).create();

	@BeforeEach
	void setUp() {
		given(tokens.createAccessToken(eq(USER_ID), eq(1), any(), any())).willReturn(token);
		given(infos.ensureAnalyticsId(eq(USER_ID), anyString())).willReturn(ANALYTICS_ID);
	}

	@Test
	@DisplayName("분석 사용자 ID: 같은 DB 트랜잭션에서 무작위 UUID v4 후보로 ensureAnalyticsId 를 부르고, 저장된 값을 응답에 싣는다")
	void completionCarriesStoredAnalyticsId() {
		LoginStep.Completed completed = completion.completeVerified(user, DEVICE);

		ArgumentCaptor<String> candidate = ArgumentCaptor.forClass(String.class);
		InOrder order = inOrder(infos, sessions);
		order.verify(infos).registerDevice(eq(USER_ID), eq(DEVICE), any());
		order.verify(infos).ensureAnalyticsId(eq(USER_ID), candidate.capture());
		order.verify(sessions).start(eq(USER_ID), eq(token), any()); // 토큰·세션은 DB 기록(분석 ID 포함) 뒤
		assertThat(candidate.getValue()).matches(UUID_V4);
		assertThat(completed.getSession().getAnalyticsId()).isEqualTo(ANALYTICS_ID); // 후보가 아니라 저장된 값
		assertThat(txManager.commits).isEqualTo(1);
	}

	@Test
	@DisplayName("OTP·비밀번호 변경을 거친 완료는 새 기기 비밀키를 발급하고 DB 에는 해시만 저장한다")
	void verifiedIssuesNewDeviceSecret() {
		LoginStep.Completed completed = completion.completeVerified(user, DEVICE);

		String secret = completed.getSession().getDeviceSecret();
		assertThat(secret).isNotBlank();
		assertThat(completed.getSession().getDeviceState()).isEqualTo(DeviceState.MATCH);
		InOrder order = inOrder(accountLock, infos, sessions);
		order.verify(accountLock).clearFailCount(USER_ID);
		order.verify(infos).registerDevice(USER_ID, DEVICE, Sha256.hex(secret));
		order.verify(sessions).start(eq(USER_ID), eq(token), any()); // 세션 교체는 DB 기록 뒤
		assertThat(txManager.commits).isEqualTo(1);
	}

	@Test
	@DisplayName("완료 응답 loginType 은 DB 원래 코드다(기존 MMS SMS 2 는 2, MATCH)")
	void completionKeepsLegacyLoginTypeCode() {
		User legacySms = User.with().userId(USER_ID).loginTypeCode(2).userType(1).oldPasswords(List.of())
				.useType(UseType.ACTIVE).create();

		LoginStep.Completed completed = completion.completeVerified(legacySms, DEVICE);

		assertThat(completed.getSession().getLoginType()).isEqualTo(2);
		assertThat(completed.getSession().getDeviceState()).isEqualTo(DeviceState.MATCH);
	}

	@Test
	@DisplayName("다른 계정과 같은 기기 ID 로 동시에 완료해 UNIQUE 에 걸리면 트랜잭션 전체를 한 번 다시 실행한다")
	void retriesOnceOnDeviceIdConflict() {
		willThrow(new DuplicateKeyException("uq_user_info_device")).willDoNothing()
				.given(infos).registerDevice(eq(USER_ID), eq(DEVICE), any());

		LoginStep.Completed completed = completion.completeVerified(user, DEVICE);

		assertThat(completed.getAccessToken()).isEqualTo("access");
		verify(accountLock, times(2)).clearFailCount(USER_ID); // 롤백된 첫 트랜잭션까지 처음부터 다시
		assertThat(txManager.rollbacks).isEqualTo(1);
		assertThat(txManager.commits).isEqualTo(1);
	}

	@Test
	@DisplayName("재시도도 실패하면 원래 예외를 그대로 올리고 토큰·세션은 만들지 않는다")
	void rethrowsWhenConflictPersists() {
		willThrow(new DuplicateKeyException("uq_user_info_device"))
				.given(infos).registerDevice(eq(USER_ID), eq(DEVICE), any());

		assertThatThrownBy(() -> completion.completeVerified(user, DEVICE)).isInstanceOf(DuplicateKeyException.class);
		verify(infos, times(2)).registerDevice(eq(USER_ID), eq(DEVICE), any());
		verify(sessions, never()).start(any(), any(), any());
		assertThat(txManager.commits).isZero();
	}

	@Test
	@DisplayName("토큰의 auth_time 은 로그인 완료 시각이다(recent-auth 기준)")
	void issuesAuthTimeAtCompletion() {
		completion.completeVerified(user, DEVICE);

		verify(tokens).createAccessToken(eq(USER_ID), eq(1), any(), eq(clock.instant()));
	}

	@Test
	@DisplayName("그 사이 다른 요청으로 잠겼으면 잠금을 풀지 않고 400 ACCOUNT_LOCKED, DB 기록은 롤백하고 토큰·세션은 만들지 않는다")
	void lockedMeanwhileRollsBack() {
		willThrow(new BusinessException(AuthErrorCode.ACCOUNT_LOCKED)).given(accountLock).clearFailCount(USER_ID);

		assertThatThrownBy(() -> completion.completeVerified(user, DEVICE)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.ACCOUNT_LOCKED));
		verify(accountLock, times(1)).clearFailCount(USER_ID); // 재시도 대상 아님
		verify(sessions, never()).start(any(), any(), any());
		assertThat(txManager.rollbacks).isEqualTo(1);
	}

	@Test
	@DisplayName("잠금 대기 시간 초과(CannotAcquireLockException)는 다시 기다리지 않고 그대로 올린다, 교착은 한 번 재시도")
	void retriesDeadlockButNotLockWaitTimeout() {
		willThrow(new CannotAcquireLockException("lock wait timeout"))
				.given(infos).registerDevice(eq(USER_ID), eq(DEVICE), any());
		assertThatThrownBy(() -> completion.completeVerified(user, DEVICE)).isInstanceOf(CannotAcquireLockException.class);
		verify(infos, times(1)).registerDevice(eq(USER_ID), eq(DEVICE), any());

		willThrow(new PessimisticLockingFailureException("deadlock")).willDoNothing()
				.given(infos).registerDevice(eq(USER_ID), eq(DEVICE), any());
		assertThat(completion.completeVerified(user, DEVICE).getAccessToken()).isEqualTo("access");
	}

	/** 커밋 횟수만 세는 테스트용 트랜잭션 매니저 */
	private static final class CountingTransactionManager implements PlatformTransactionManager {

		private int commits;
		private int rollbacks;

		@Override
		public TransactionStatus getTransaction(TransactionDefinition definition) {
			return new SimpleTransactionStatus();
		}

		@Override
		public void commit(TransactionStatus status) {
			commits++;
		}

		@Override
		public void rollback(TransactionStatus status) {
			rollbacks++;
		}
	}

	@Test
	@DisplayName("완료 응답의 biometricEnrolled·biometricKeyId(키 ID 앞 8자)는 기기 등록을 반영한 뒤의 생체 키 등록 상태다")
	void reportsBiometricEnrollment() {
		String keyId = "9c0d71ab" + "e".repeat(56);
		given(infos.find(USER_ID)).willReturn(Optional.of(UserInfo.with().userId(USER_ID).bioPublicKey("pk").bioKeyId(keyId).create()));

		LoginStep.Completed completed = completion.completeVerified(user, DEVICE);

		assertThat(completed.getSession().isBiometricEnrolled()).isTrue();
		assertThat(completed.getSession().getBiometricKeyId()).isEqualTo("9c0d71ab");
		InOrder order = inOrder(infos);
		order.verify(infos).registerDevice(USER_ID, DEVICE, Sha256.hex(completed.getSession().getDeviceSecret()));
		order.verify(infos).find(USER_ID);
	}

	@Test
	@DisplayName("생체 키가 없으면 biometricEnrolled=false, biometricKeyId 는 null(응답에서 생략)")
	void reportsNoBiometric() {
		SessionResult session = completion.completeVerified(user, DEVICE).getSession();

		assertThat(session.isBiometricEnrolled()).isFalse();
		assertThat(session.getBiometricKeyId()).isNull();
		assertThat(AuthSessionResponse.from(session, "access").getBiometricKeyId()).isNull();
	}
}
