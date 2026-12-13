package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.StepUpSendCommand;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/** 본인 확인 인증번호 발송 요청. channel: KAKAO | SMS | EMAIL */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class StepUpOtpSendRequest {

	@NotBlank
	@Size(max = 10)
	private final String channel;

	public StepUpSendCommand toCommand() {
		return StepUpSendCommand.with()
				.channel(OtpChannel.parse(channel).orElse(null)) // 문자열 → 수단은 여기서 한 번만 바꾼다
				.create();
	}
}
