package com.korpay.merchant.auth.application;

import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 잠금·세션·비밀번호 정책 설정 (prefix: auth). 값이 잘못되면 서버가 기동되지 않는다. */
@Validated
@ConfigurationProperties(prefix = "auth")
@Getter
@AllArgsConstructor
public class AuthProperties {

	/** user.password_fail_count 가 이 값에 도달하면 잠금. 비밀번호·OTP·생체 서명·본인 확인 오류 합산 */
	@Positive
	private final int maxFailCount;

	/** 마지막 비밀번호 변경 후 이 일수가 지나면 변경 필수 */
	@Positive
	private final int passwordExpireDays;

	/** 마지막 요청 후 이 시간 동안 활동이 없으면 로그인 세션 만료 (Access-Token 만료가 절대 상한) */
	@Positive
	private final int sessionIdleMinutes;

	/** 비밀번호 변경 챌린지 토큰(임시·만료 비밀번호)의 유효시간(초) */
	@Positive
	private final long passwordChangeChallengeSeconds;
}
