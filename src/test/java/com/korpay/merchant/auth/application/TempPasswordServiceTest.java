package com.korpay.merchant.auth.application;

import static com.korpay.merchant.auth.application.OtpServiceFixture.CLOCK;
import static com.korpay.merchant.auth.application.OtpServiceFixture.USER_ID;
import static com.korpay.merchant.auth.application.OtpServiceFixture.challenge;
import static com.korpay.merchant.auth.application.OtpServiceFixture.info;
import static com.korpay.merchant.auth.application.OtpServiceFixture.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 비밀번호 변경 단계(임시·만료): 이미 바꾼 상태 → 현재 비밀번호(합산) → 규칙 → 챌린지 소진 → 저장 → 로그인 완료. */
class TempPasswordServiceTest {

	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final SessionService sessions = mock(SessionService.class);
	private final ChallengeService challenges = mock(ChallengeService.class);
	private final LoginCompletion completion = mock(LoginCompletion.class);
	private final AccountLockService accountLock =
			new AccountLockService(users, mock(UserInfoRepository.class), sessions, authProps, CLOCK);
	private final PasswordService passwordService =
			new PasswordService(users, mock(UserInfoRepository.class), accountLock, sessions, mock(TokenProvider.class), CLOCK);
	private final TempPasswordService service = new TempPasswordService(users, accountLock, challenges, passwordService,
			completion, new PasswordChangePolicy(authProps, CLOCK), CLOCK);

	@BeforeEach
	void setUp() {
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(users.failCount(USER_ID)).willReturn(1);
	}

	@Test
	@DisplayName("이미 비밀번호를 바꿔 변경이 필요 없는 상태면 401 CHALLENGE_EXPIRED")
	void alreadyChanged() {
		givenChallenge(user(1, false));

		assertError(() -> service.changeTempPassword(command("Right1234!", "Brand1234!")), AuthErrorCode.CHALLENGE_EXPIRED);
	}

	@Test
	@DisplayName("현재 비밀번호가 틀리면 400 CURRENT_PASSWORD_INVALID, 챌린지는 소진하지 않는다")
	void wrongCurrentPassword() {
		givenChallenge(user(1, true));

		assertError(() -> service.changeTempPassword(command("Wrong1234!", "Brand1234!")), AuthErrorCode.CURRENT_PASSWORD_INVALID);
		verify(challenges, never()).consume(any());
	}

	@Test
	@DisplayName("성공하면 챌린지를 소진하고 저장한 뒤 로그인 완료(새 기기 비밀키 발급은 LoginCompletion)")
	void completes() {
		User user = user(1, true);
		givenChallenge(user);
		given(users.findById(USER_ID)).willReturn(Optional.of(user));
		LoginStep.Completed completed = new LoginStep.Completed(SessionResult.with().userId(USER_ID).create(), "access");
		given(completion.completeVerified(eq(user), any())).willReturn(completed);

		assertThat(service.changeTempPassword(command("Right1234!", "Brand1234!"))).isSameAs(completed);
		verify(challenges).consume(any());
		verify(users).changePassword(eq(USER_ID), eq("Brand1234!"), any());
	}

	private void givenChallenge(User user) {
		given(challenges.loadPasswordChange("token")).willReturn(challenge(user, info().create()));
	}

	private static TempPasswordChangeCommand command(String current, String next) {
		return TempPasswordChangeCommand.with().challengeToken("token").currentPassword(current).newPassword(next).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
