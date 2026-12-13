package com.korpay.merchant.auth.infrastructure.biometric;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 생체(기기 키 서명) 로그인 설정 (prefix: auth.biometric). 값이 잘못되면 서버가 기동되지 않는다. */
@Validated
@ConfigurationProperties(prefix = "auth.biometric")
@Getter
@AllArgsConstructor
public class BiometricProperties {

	/** 서명할 챌린지 유효시간(실제 만료 기준) */
	@Positive
	private final long challengeTtlSeconds;

	/** JWS aud(이 서버). 다른 서비스용 서명과 섞이지 않게 한다 */
	@NotBlank
	private final String audience;

	/** JWS azp(이 앱) */
	@NotBlank
	private final String authorizedParty;

	/** 폰 시계 오차 허용: iat 는 서버 시각 ± 이 값, exp 는 서버 시각 - 이 값 이후 */
	@PositiveOrZero
	private final long clockSkewSeconds;

	/** 생체 등록을 본인 확인 없이 허용하는 시간: 2단계 인증(auth_time) 또는 step-up 성공 뒤 이 시간 안 */
	@Positive
	private final long recentAuthSeconds;
}
