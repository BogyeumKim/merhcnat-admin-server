package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.OtpChannel;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** OTP 검증 요청. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class OtpVerifyCommand {

	private final String challengeToken;

	/** 고른 수단. 알 수 없는 문자열이면 null (정책 검사에서 400 OTP_CHANNEL_INVALID) */
	private final @Nullable OtpChannel channel;

	private final String otp;
}
