package com.korpay.merchant.auth.infrastructure.otp;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** OTP 정책 설정 (prefix: otp). 시간 단위는 초. 값이 잘못되면 서버가 기동되지 않는다. */
@Validated
@ConfigurationProperties(prefix = "otp")
@Getter
@AllArgsConstructor
public class OtpProperties {

	/** SMS/카카오 OTP 자릿수 */
	@Min(4)
	@Max(10)
	private final int length;

	/** login 후 2단계 인증을 끝내야 하는 기본 시간. 발송마다 (OTP 만료 + 60초)까지 연장 */
	@Positive
	private final long challengeTtlSeconds;

	/** 위 연장의 절대 상한(로그인 시점 기준) */
	@Positive
	private final long challengeMaxSeconds;

	/** OTP 코드 유효시간 */
	@Positive
	private final long ttlSeconds;

	/** 앱 "N초 후 다시 받기" 힌트(resendAfterSeconds). 서버는 이 값으로 막지 않는다 */
	@Positive
	private final long resendHintSeconds;

	/** 로그인 1회(또는 step-up 세션)당 최대 발송 횟수(수단 합산) */
	@Positive
	private final int maxSendsPerChallenge;

	/** OTP HMAC 키 (application-local.yaml) */
	@NotBlank
	private final String hashSecret;

	/** 개발용 고정 OTP(발송·TOTP 모두 이 값). local 프로필 단독이 아니면 기동을 막는다 */
	private final @Nullable String devFixedCode;

	public boolean hasDevFixedCode() {
		return devFixedCode != null && !devFixedCode.isBlank();
	}
}
