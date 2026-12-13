package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.OtpVerifyCommand;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.support.OtpInput;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/** OTP 검증 요청. channel: TOTP | KAKAO | SMS | EMAIL */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class OtpVerifyRequest {

	@NotBlank
	@Size(max = 2048)
	private final String challengeToken;

	@NotBlank
	@Size(max = 10)
	private final String channel;

	@NotBlank
	@Size(max = 10)
	private final String otp;

	public OtpVerifyCommand toCommand() {
		return OtpVerifyCommand.with()
				.challengeToken(challengeToken)
				.channel(OtpChannel.parse(channel).orElse(null)) // 문자열 → 수단은 여기서 한 번만 바꾼다
				.otp(OtpInput.normalize(otp)) // 붙여넣기 공백·하이픈 제거(형식 오류로 실패 횟수가 늘지 않게)
				.create();
	}
}
