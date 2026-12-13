package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.OtpChannel;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 본인 확인 인증번호 발송 결과 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StepUpSentResult {

	private final OtpChannel channel;

	/** 마스킹된 수신처 (휴대폰 또는 이메일) */
	private final String maskedDestination;

	/** 인증번호 유효시간(초) */
	private final long expiresInSeconds;

	/** 앱 "N초 후 다시 받기" 힌트(서버는 막지 않는다) */
	private final long resendAfterSeconds;
}
