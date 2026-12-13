package com.korpay.merchant.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 로그인 사용자의 비밀번호 변경: 현재 비밀번호(합산) → 규칙·재사용 → 저장 → 세션 재발급. */
class PasswordServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String CURRENT = "Right1234!";
	private static final String OLD = "Older1234!";

	private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final SessionService sessions = mock(SessionService.class);
	private final TokenProvider tokens = mock(TokenProvider.class);
	private final AccountLockService accountLock =
			new AccountLockService(users, mock(UserInfoRepository.class), sessions, authProps, clock);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final PasswordService service = new PasswordService(users, infos, accountLock, sessions, tokens, clock);

	/** 이 토큰의 2단계 인증 완료 시각(auth_time). 비밀번호 변경으로 재발급해도 바뀌지 않아야 한다 */
	private static final Instant AUTH_TIME = Instant.parse("2026-11-28T09:00:00Z");

	private final AuthUser auth = AuthUser.with().userId(USER_ID).deviceIdHash("dvh").jti("old-jti").authTime(AUTH_TIME)
			.expiresAt(Instant.parse("2026-11-30T00:00:00Z")).create();

	@BeforeEach
	void setUp() {
		given(users.findById(USER_ID)).willReturn(Optional.of(User.with()
				.userId(USER_ID)
				.password(PasswordHash.of(CURRENT))
				.oldPasswords(List.of(PasswordHash.of(OLD)))
				.useType(UseType.ACTIVE)
				.userType(1)
				.create()));
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(users.failCount(USER_ID)).willReturn(1);
	}

	@Test
	@DisplayName("현재 비밀번호가 틀리면 400 CURRENT_PASSWORD_INVALID (로그인 오류와 합산)")
	void wrongCurrentPassword() {
		assertError(() -> service.change(auth, "Wrong1234!", "Brand1234!"), AuthErrorCode.CURRENT_PASSWORD_INVALID);
		verify(users).reserveAttempt(eq(USER_ID), anyInt());
		verify(users, never()).changePassword(any(), any(), any());
	}

	@Test
	@DisplayName("규칙 위반은 400 PASSWORD_POLICY_VIOLATION, 최근 비밀번호 재사용은 400 PASSWORD_REUSED")
	void policyAndReuse() {
		assertError(() -> service.change(auth, CURRENT, "short"), AuthErrorCode.PASSWORD_POLICY_VIOLATION);
		assertError(() -> service.change(auth, CURRENT, OLD), AuthErrorCode.PASSWORD_REUSED);
		verify(users, never()).changePassword(any(), any(), any());
	}

	@Test
	@DisplayName("성공하면 저장(오류 횟수 초기화 포함)하고 같은 기기로 새 토큰을 발급해 세션을 교체한다(auth_time 은 이전 토큰 값을 이어받음)")
	void changesAndReissuesSession() {
		AccessToken issued = AccessToken.with().value("new-token").jti("new-jti").expiresAt(Instant.parse("2026-11-30T00:00:00Z")).create();
		given(tokens.createAccessToken(USER_ID, 1, "dvh", AUTH_TIME)).willReturn(issued); // 비밀번호만으로 recent-auth 창을 다시 열지 않는다

		given(infos.ensureAnalyticsId(eq(USER_ID), anyString())).willReturn("00000000-0000-4000-8000-000000000001");

		PasswordChangeResult result = service.change(auth, CURRENT, "Brand1234!");

		assertThat(result.getAccessToken()).isSameAs(issued);
		assertThat(result.getAnalyticsId()).isEqualTo("00000000-0000-4000-8000-000000000001");
		verify(users).changePassword(eq(USER_ID), eq("Brand1234!"), any());
		verify(sessions).start(USER_ID, issued, "dvh");
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
