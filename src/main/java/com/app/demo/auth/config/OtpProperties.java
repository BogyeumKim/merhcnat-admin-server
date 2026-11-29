package com.app.demo.auth.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * OTP 정책 설정 (prefix: otp). 시간 단위는 초. 값이 잘못되면 서버가 기동되지 않는다.
 *
 * @param length               SMS/카카오 OTP 자릿수
 * @param challengeTtlSeconds  login(1단계) 후 MFA 를 끝내야 하는 기본 제한시간. OTP 를 발송할 때마다 (OTP 만료 + 60초)까지 연장된다
 * @param challengeMaxSeconds  MFA 챌린지의 절대 상한(로그인 시점 기준). 발송으로 연장해도 이 시간을 넘지 않는다
 * @param ttlSeconds           OTP 코드 유효시간
 * @param resendHintSeconds    앱의 "N초 후 다시 받기" 표시용 힌트(응답의 resendAfterSeconds). 서버는 이 값으로 재발송을 막지 않는다
 * @param maxSendsPerChallenge MFA 챌린지 1개(로그인 1회)당 최대 발송 횟수(수단 합산). 넘으면 처음부터 다시 로그인
 * @param hashSecret           OTP HMAC 키 (application-local.yaml)
 * @param devFixedCode         개발용 고정 OTP. 값이 있으면 발송 코드와 TOTP 통과 코드가 모두 이 값이 된다. local 프로필 단독이 아니면 기동을 막는다
 */
@Validated
@ConfigurationProperties(prefix = "otp")
public record OtpProperties(
		@Min(4) @Max(10) int length,
		@Positive long challengeTtlSeconds,
		@Positive long challengeMaxSeconds,
		@Positive long ttlSeconds,
		@Positive long resendHintSeconds,
		@Positive int maxSendsPerChallenge,
		@NotBlank String hashSecret,
		@Nullable String devFixedCode) {

	/** 개발용 고정 OTP 가 설정돼 있는지 */
	public boolean hasDevFixedCode() {
		return devFixedCode != null && !devFixedCode.isBlank();
	}
}
