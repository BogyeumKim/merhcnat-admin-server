package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.StepUpSentResult;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 본인 확인 인증번호 발송 성공(200) 본문 */
@JsonPropertyOrder({"channel", "maskedDestination", "expiresInSeconds", "resendAfterSeconds"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StepUpOtpSentResponse {

	private final String channel;

	private final String maskedDestination;

	/** 인증번호 유효시간(초) */
	private final long expiresInSeconds;

	/** "N초 후 다시 받기" 타이머 힌트(서버는 막지 않는다) */
	private final long resendAfterSeconds;

	public static StepUpOtpSentResponse from(StepUpSentResult r) {
		return StepUpOtpSentResponse.with()
				.channel(r.getChannel().name())
				.maskedDestination(r.getMaskedDestination())
				.expiresInSeconds(r.getExpiresInSeconds())
				.resendAfterSeconds(r.getResendAfterSeconds())
				.create();
	}
}
