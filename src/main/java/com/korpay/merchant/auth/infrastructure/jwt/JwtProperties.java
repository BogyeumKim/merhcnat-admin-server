package com.korpay.merchant.auth.infrastructure.jwt;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** JWT 설정 (prefix: jwt). 값이 잘못되면 서버가 기동되지 않는다. 키 값은 application-local.yaml(git 제외)에 둔다. */
@Validated
@ConfigurationProperties(prefix = "jwt")
@Getter
@AllArgsConstructor
public class JwtProperties {

	/** Access-Token HMAC 서명 키(32바이트 이상, 길이로 HS256/384/512 결정) */
	@NotBlank
	@Size(min = 32)
	private final String secret;

	/** 챌린지 토큰(mfa·pwc) 서명 키. access 키와 분리해 한쪽이 새도 다른 쪽을 위조할 수 없다 */
	@NotBlank
	@Size(min = 32)
	private final String challengeSecret;

	/** Access-Token 유효시간(분) */
	@Positive
	private final long expirationMinutes;
}
