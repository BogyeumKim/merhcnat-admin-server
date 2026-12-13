package com.korpay.merchant.auth.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.auth.api.dto.OtpVerifyRequest;
import com.korpay.merchant.auth.api.dto.StepUpOtpVerifyRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OtpInputTest {

	@ParameterizedTest
	@ValueSource(strings = {"123456", " 123456 ", "123 456", "123-456", "12 34-56", "\t123456\n", "123 456", "123　456"})
	void removesSpacesAndHyphens(String input) {
		assertThat(OtpInput.normalize(input)).isEqualTo("123456");
	}

	@Test
	void keepsOtherCharacters() {
		assertThat(OtpInput.normalize("12a456")).isEqualTo("12a456");
		assertThat(OtpInput.normalize("１２３４５６")).isEqualTo("１２３４５６");
	}

	@Test
	void loginAndStepUpRequestsNormalizeOtp() {
		OtpVerifyRequest login = OtpVerifyRequest.with().challengeToken("t").channel("SMS").otp(" 123-456 ").create();
		StepUpOtpVerifyRequest stepUp = StepUpOtpVerifyRequest.with().otp("123 456").create();

		assertThat(login.toCommand().getOtp()).isEqualTo("123456");
		assertThat(stepUp.toCommand().getOtp()).isEqualTo("123456");
	}
}
