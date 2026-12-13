package com.korpay.merchant.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 로그인 비밀번호 확인과 잠금: 잠긴 계정은 비밀번호를 비교하지 않고 항상 400 ACCOUNT_LOCKED. */
class AccountLockServiceTest {

	private static final String USER_ID = "lock_test";
	private static final String PASSWORD = "Right1234!";

	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final SessionService sessions = mock(SessionService.class);
	private final AccountLockService service =
			new AccountLockService(users, infos, sessions, new AuthProperties(5, 90, 15, 300), Clock.system(ZoneId.of("Asia/Seoul")));

	private final User user = User.with()
			.userId(USER_ID)
			.password(PasswordHash.of(PASSWORD))
			.oldPasswords(List.of())
			.create();

	@BeforeEach
	void setUp() {
		given(infos.find(USER_ID)).willReturn(Optional.of(UserInfo.with().userId(USER_ID).create()));
	}

	@Test
	@DisplayName("이미 잠긴 계정은 비밀번호가 맞아도 틀려도 똑같이 400 ACCOUNT_LOCKED (비밀번호 대입으로 정답을 가려낼 수 없다)")
	void lockedAccountAlwaysLocked() {
		given(users.reserveAttempt(USER_ID, 5)).willReturn(false);

		assertError(() -> service.verifyLoginPassword(user, PASSWORD), AuthErrorCode.ACCOUNT_LOCKED);
		assertError(() -> service.verifyLoginPassword(user, "Wrong1234!"), AuthErrorCode.ACCOUNT_LOCKED);
	}

	@Test
	@DisplayName("한도 전의 오답은 401 INVALID_CREDENTIALS")
	void wrongPasswordBeforeLimit() {
		given(users.reserveAttempt(USER_ID, 5)).willReturn(true);
		given(users.failCount(USER_ID)).willReturn(2);

		assertError(() -> service.verifyLoginPassword(user, "Wrong1234!"), AuthErrorCode.INVALID_CREDENTIALS);
		verify(sessions, never()).end(any());
	}

	@Test
	@DisplayName("한도에 도달하는 오답은 400 ACCOUNT_LOCKED 이고 기존 로그인 세션을 끊는다")
	void lockingAttemptEndsSession() {
		given(users.reserveAttempt(USER_ID, 5)).willReturn(true);
		given(users.failCount(USER_ID)).willReturn(5);

		assertError(() -> service.verifyLoginPassword(user, "Wrong1234!"), AuthErrorCode.ACCOUNT_LOCKED);
		verify(infos).markLocked(any(), any());
		verify(sessions).end(USER_ID);
	}

	@Test
	@DisplayName("없는 아이디도 같은 단계(조건부 UPDATE·횟수 조회)를 거쳐 401 INVALID_CREDENTIALS")
	void unknownUserGoesThroughSameSteps() {
		BusinessException e = service.unknownUser("no_such_user", "Any1234!");

		assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS);
		verify(users).reserveAttempt(any(), anyInt());
		verify(users).failCount("no_such_user");
	}

	@Test
	@DisplayName("인증 성공 뒤 초기화는 조건부: 그 사이 잠겼으면 풀지 않고 400 ACCOUNT_LOCKED")
	void clearFailCountKeepsConcurrentLock() {
		given(users.resetFailCount("unit_user", 5)).willReturn(true);
		service.clearFailCount("unit_user");

		given(users.resetFailCount("unit_user", 5)).willReturn(false); // 다른 요청이 한도에 도달시킴
		assertError(() -> service.clearFailCount("unit_user"), AuthErrorCode.ACCOUNT_LOCKED);
	}

	@Test
	@DisplayName("로그인 상태 계정 작업 전 확인: 없는 사용자는 401 UNAUTHORIZED, 잠긴 계정은 정지 여부보다 먼저 400 ACCOUNT_LOCKED")
	void requireUsableChecksUserThenLock() {
		given(users.findById("gone")).willReturn(Optional.empty());
		assertError(() -> service.requireUsable("gone"), CommonErrorCode.UNAUTHORIZED);

		User locked = User.with().userId(USER_ID).password(PasswordHash.of(PASSWORD)).oldPasswords(List.of())
				.passwordFailCount(5).useType(UseType.SUSPENDED).create();
		given(users.findById(USER_ID)).willReturn(Optional.of(locked));
		assertError(() -> service.requireUsable(USER_ID), AuthErrorCode.ACCOUNT_LOCKED);
	}

	private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
