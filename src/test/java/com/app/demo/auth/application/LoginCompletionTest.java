package com.app.demo.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import com.app.demo.auth.config.AuthProperties;
import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.DeviceState;
import com.app.demo.user.domain.UseType;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** 로그인 완료: DB 기록(한 트랜잭션) → 토큰 발급 → 세션 교체. OTP·비밀번호 변경을 거친 완료만 새 기기 비밀키를 발급한다. */
class LoginCompletionTest {

	private static final String USER_ID = "unit_user";
	private static final DeviceInfo DEVICE = DeviceInfo.of("device-1", "ANDROID", null, null, null);

	private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final TokenProvider tokens = mock(TokenProvider.class);
	private final SessionService sessions = mock(SessionService.class);
	private final CountingTransactionManager txManager = new CountingTransactionManager();
	private final LoginCompletion completion = new LoginCompletion(users, infos, tokens, new AuthProperties(5, 90, 15, 300),
			sessions, new TransactionTemplate(txManager), clock);

	private final User user = User.with().userId(USER_ID).loginTypeCode(1).userType(1).oldPasswords(List.of())
			.useType(UseType.ACTIVE).create();
	private final AccessToken token = AccessToken.with().value("access").jti("jti").expiresAt(Instant.parse("2026-11-30T00:00:00Z")).create();

	@BeforeEach
	void setUp() {
		given(tokens.createAccessToken(eq(USER_ID), eq(1), any())).willReturn(token);
	}

	@Test
	@DisplayName("OTP·비밀번호 변경을 거친 완료는 새 기기 비밀키를 발급하고 DB 에는 해시만 저장한다")
	void verifiedIssuesNewDeviceSecret() {
		LoginStep.Completed completed = completion.completeVerified(user, DEVICE);

		String secret = completed.session().getDeviceSecret();
		assertThat(secret).isNotBlank();
		assertThat(completed.session().getDeviceState()).isEqualTo(DeviceState.MATCH);
		InOrder order = inOrder(users, infos, sessions);
		order.verify(users).resetFailCount(USER_ID);
		order.verify(infos).registerDevice(USER_ID, DEVICE, Sha256.hex(secret));
		order.verify(sessions).start(eq(USER_ID), eq(token), any()); // 세션 교체는 DB 기록 뒤
		assertThat(txManager.commits).isEqualTo(1);
	}

	@Test
	@DisplayName("신뢰 기기로 바로 완료하면 기존 기기 비밀키를 유지한다(새로 발급하지 않음)")
	void trustedKeepsDeviceSecret() {
		LoginStep.Completed completed = completion.complete(user, DEVICE);

		assertThat(completed.session().getDeviceSecret()).isNull();
		assertThat(completed.accessToken()).isEqualTo("access");
		inOrder(infos).verify(infos).registerDevice(eq(USER_ID), eq(DEVICE), isNull());
	}

	@Test
	@DisplayName("생체로 완료해도 응답 loginType 은 OTP 경로처럼 DB 원래 코드다(기존 MMS SMS 2 는 2, MATCH)")
	void biometricCompletionKeepsLegacyLoginTypeCode() {
		User legacySms = User.with().userId(USER_ID).loginTypeCode(2).userType(1).oldPasswords(List.of())
				.useType(UseType.ACTIVE).create();

		LoginStep.Completed completed = completion.complete(legacySms, DEVICE);

		assertThat(completed.session().getLoginType()).isEqualTo(2);
		assertThat(completed.session().getDeviceState()).isEqualTo(DeviceState.MATCH);
	}

	/** 커밋 횟수만 세는 테스트용 트랜잭션 매니저 */
	private static final class CountingTransactionManager implements PlatformTransactionManager {

		private int commits;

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
		}
	}

	@Test
	@DisplayName("완료 응답의 biometricEnrolled 는 기기 등록을 반영한 뒤의 생체 키 등록 여부다")
	void reportsBiometricEnrollment() {
		given(infos.find(USER_ID)).willReturn(Optional.of(UserInfo.with().userId(USER_ID).bioPublicKey("pk").create()));

		assertThat(completion.complete(user, DEVICE).session().isBiometricEnrolled()).isTrue();
		InOrder order = inOrder(infos);
		order.verify(infos).registerDevice(USER_ID, DEVICE, null);
		order.verify(infos).find(USER_ID);
	}

	@Test
	@DisplayName("생체 키가 없으면 biometricEnrolled=false")
	void reportsNoBiometric() {
		assertThat(completion.completeVerified(user, DEVICE).session().isBiometricEnrolled()).isFalse();
	}
}
