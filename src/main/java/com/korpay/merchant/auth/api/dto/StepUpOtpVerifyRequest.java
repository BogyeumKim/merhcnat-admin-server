package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.StepUpVerifyCommand;
import com.korpay.merchant.auth.support.OtpInput;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/** 본인 확인 인증번호 검증 요청 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class StepUpOtpVerifyRequest {

	@NotBlank
	@Size(max = 10)
	private final String otp;

	public StepUpVerifyCommand toCommand() {
		return StepUpVerifyCommand.with().otp(OtpInput.normalize(otp)).create();
	}
}
