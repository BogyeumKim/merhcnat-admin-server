package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import static com.korpay.merchant.auth.application.OtpServiceFixture.CLOCK;
import static com.korpay.merchant.auth.application.OtpServiceFixture.NOW;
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

import com.korpay.merchant.auth.infrastructure.otp.OtpHasher;
import com.korpay.merchant.auth.infrastructure.otp.TotpVerifier;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.PasswordChangeReason;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.util.OptionalLong;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** OTP 검증: 코드 틀림(합산)·만료·TOTP 재사용 → 챌린지 소진 → 비밀번호 변경 필요 / 로그인 완료. */
class OtpVerifyServiceTest {

	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final TotpVerifier totp = mock(TotpVerifier.class);
	private final OtpHasher hasher = mock(OtpHasher.class);
	private final ChallengeService challenges = mock(ChallengeService.class);
	private final LoginCompletion completion = mock(LoginCompletion.class);
	private final AccountLockService accountLock =
			new AccountLockService(users, infos, mock(SessionService.class), authProps, CLOCK);
	private final OtpVerifyService service = new OtpVerifyService(infos, totp, hasher,
			new OtpProperties(6, 300, 900, 180, 60, 5, "test-hash-secret", null), accountLock, challenges, completion,
			new PasswordChangePolicy(authProps, CLOCK), CLOCK);

	private final UserInfo validSmsOtp = info().otpCodeHash("stored").otpChannel("SMS").otpExpiresAt(NOW.plusMinutes(3)).create();

	@BeforeEach
	void setUp() {
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(users.failCount(USER_ID)).willReturn(1);
	}

	@Test
	@DisplayName("틀린 코드는 401 OTP_INVALID + 남은 횟수(로그인 오류와 합산)")
	void wrongCode() {
		givenChallenge(user(1, false), validSmsOtp);
		given(hasher.matches(USER_ID, "000000", "stored")).willReturn(false);

		assertThatThrownBy(() -> service.verifyOtp(command(OtpChannel.SMS, "000000")))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.OTP_INVALID);
					assertThat(e.getData()).isInstanceOfSatisfying(ErrorData.class,
							d -> assertThat(d.getRemainingAttempts()).isEqualTo(4));
				});
		verify(challenges, never()).consume(any());
	}

	@Test
	@DisplayName("만료됐거나 다른 수단으로 보낸 코드는 401 OTP_EXPIRED")
	void expiredCode() {
		givenChallenge(user(1, false), info().otpCodeHash("stored").otpChannel("SMS").otpExpiresAt(NOW.minusSeconds(1)).create());
		assertError(() -> service.verifyOtp(command(OtpChannel.SMS, "123456")), AuthErrorCode.OTP_EXPIRED);

		givenChallenge(user(1, false), validSmsOtp);
		assertError(() -> service.verifyOtp(command(OtpChannel.KAKAO, "123456")), AuthErrorCode.OTP_EXPIRED);
	}

	@Test
	@DisplayName("이미 쓴(같거나 이전) TOTP time-step 은 401 OTP_INVALID")
	void totpReplay() {
		givenChallenge(user(0, false), info().lastTotpStep(100L).create());
		given(totp.verify(any(), eq("123456"))).willReturn(OptionalLong.of(100));

		assertError(() -> service.verifyOtp(command(OtpChannel.TOTP, "123456")), AuthErrorCode.OTP_INVALID);
	}

	@Test
	@DisplayName("코드가 맞으면 챌린지를 소진하고 로그인 완료(기기 등록·토큰은 LoginCompletion)")
	void completes() {
		User user = user(1, false);
		givenChallenge(user, validSmsOtp);
		given(hasher.matches(USER_ID, "123456", "stored")).willReturn(true);
		given(infos.consumeOtp(USER_ID, "stored")).willReturn(true);
		LoginStep.Completed completed = new LoginStep.Completed(SessionResult.with().userId(USER_ID).create(), "access");
		given(completion.completeVerified(eq(user), any())).willReturn(completed);

		assertThat(service.verifyOtp(command(OtpChannel.SMS, "123456"))).isSameAs(completed);
		verify(challenges).consume(any());
		verify(infos).updateLastOtpChannel(USER_ID, "SMS");
	}

	@Test
	@DisplayName("임시비밀번호면 OTP 통과 후에도 로그인을 끝내지 않고 PASSWORD_CHANGE_REQUIRED")
	void passwordChangeRequired() {
		givenChallenge(user(1, true), validSmsOtp);
		given(hasher.matches(USER_ID, "123456", "stored")).willReturn(true);
		given(infos.consumeOtp(USER_ID, "stored")).willReturn(true);
		given(challenges.issuePasswordChange(eq(USER_ID), any(), eq(PasswordChangeReason.TEMP_PASSWORD)))
				.willReturn(PasswordChangeChallenge.with().userId(USER_ID).challengeToken("pwc").reason(PasswordChangeReason.TEMP_PASSWORD).create());

		assertThat(service.verifyOtp(command(OtpChannel.SMS, "123456"))).isInstanceOf(LoginStep.PasswordChangeRequired.class);
		verify(completion, never()).completeVerified(any(), any());
	}

	private void givenChallenge(User user, UserInfo info) {
		given(challenges.loadMfa("token")).willReturn(challenge(user, info));
	}

	private static OtpVerifyCommand command(OtpChannel channel, String otp) {
		return OtpVerifyCommand.with().challengeToken("token").channel(channel).otp(otp).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
