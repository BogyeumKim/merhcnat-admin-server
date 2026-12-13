package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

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

import com.korpay.merchant.auth.infrastructure.otp.OtpHasher;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.infrastructure.otp.OtpSender;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** OTP 발송: 수단 거부 → 챌린지당 발송 상한 → 해시 저장·발송. */
class OtpSendServiceTest {

	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final OtpSender sender = mock(OtpSender.class);
	private final OtpHasher hasher = mock(OtpHasher.class);
	private final ChallengeService challenges = mock(ChallengeService.class);
	private final OtpProperties otpProps = new OtpProperties(6, 300, 900, 180, 60, 5, "test-hash-secret", null);
	private final OtpSendService service = new OtpSendService(infos, sender, hasher, otpProps, challenges,
			new OtpCodeGenerator(otpProps), CLOCK);

	@Test
	@DisplayName("알 수 없는 수단·쓸 수 없는 수단은 400 OTP_CHANNEL_INVALID, TOTP 계정의 TOTP 발송은 400 OTP_CHANNEL_NOT_SENDABLE")
	void rejectsChannel() {
		givenChallenge(user(1, false));
		assertError(() -> service.sendOtp(command(null)), AuthErrorCode.OTP_CHANNEL_INVALID);
		assertError(() -> service.sendOtp(command(OtpChannel.EMAIL)), AuthErrorCode.OTP_CHANNEL_INVALID); // 이메일 미등록

		givenChallenge(user(0, false));
		assertError(() -> service.sendOtp(command(OtpChannel.TOTP)), AuthErrorCode.OTP_CHANNEL_NOT_SENDABLE);
		verify(sender, never()).send(any(), any(), any());
	}

	@Test
	@DisplayName("챌린지당 발송 상한에 닿으면 400 OTP_SEND_LIMIT_EXCEEDED 이고 보내지 않는다")
	void sendLimit() {
		givenChallenge(user(1, false));
		given(infos.reserveOtpSend(eq(USER_ID), any(), anyInt(), any())).willReturn(false);
		given(infos.find(USER_ID)).willReturn(Optional.of(info().otpSendCount(5).create()));

		assertError(() -> service.sendOtp(command(OtpChannel.SMS)), AuthErrorCode.OTP_SEND_LIMIT_EXCEEDED);
		verify(sender, never()).send(any(), any(), any());
	}

	@Test
	@DisplayName("발송 성공: 해시만 저장하고 보낸 뒤, 남은 횟수와 마스킹된 수신처를 돌려준다")
	void sends() {
		givenChallenge(user(1, false));
		given(infos.reserveOtpSend(eq(USER_ID), any(), anyInt(), any())).willReturn(true);
		given(infos.find(USER_ID)).willReturn(Optional.of(info().otpSendCount(1).create()));
		given(hasher.hash(eq(USER_ID), any())).willReturn("code-hash");

		OtpSentResult result = service.sendOtp(command(OtpChannel.SMS));

		assertThat(result.getRemainingSends()).isEqualTo(4);
		assertThat(result.getMaskedDestination()).doesNotContain("01000000000");
		verify(infos).saveOtp(eq(USER_ID), eq("code-hash"), eq("SMS"), any(), any());
		verify(sender).send(eq(OtpChannel.SMS), eq("01000000000"), any());
	}

	private void givenChallenge(User user) {
		given(challenges.loadMfa("token")).willReturn(challenge(user, info().create()));
	}

	private static OtpSendCommand command(OtpChannel channel) {
		return OtpSendCommand.with().challengeToken("token").channel(channel).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
