package com.app.demo.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 생체(기기 키 서명) 로그인 설정 (prefix: auth.biometric). 값이 잘못되면 서버가 기동되지 않는다.
 *
 * @param challengeTtlSeconds 서명할 챌린지의 유효시간(초). 생체 확인 창을 띄우고 서명하는 데 충분한 짧은 시간(실제 만료 기준)
 * @param audience            앱이 서명할 JWS 의 aud(이 서버). 다른 서비스용 서명과 섞이지 않게 한다
 * @param authorizedParty     앱이 서명할 JWS 의 azp(이 앱 식별 값)
 * @param clockSkewSeconds    폰 시계 오차 허용(초). JWS 의 iat 는 서버 시각 ± 이 값 안, exp 는 서버 시각 - 이 값 이후여야 한다
 * @param recentAuthSeconds   생체 등록을 본인 확인 없이 허용하는 시간(초). Access-Token 발급(iat) 뒤 이 시간 안이거나,
 *                            본인 확인(step-up OTP) 성공 뒤 이 시간 안이어야 등록 챌린지를 받을 수 있다(그 외 400 STEP_UP_REQUIRED)
 */
@Validated
@ConfigurationProperties(prefix = "auth.biometric")
public record BiometricProperties(
		@Positive long challengeTtlSeconds,
		@NotBlank String audience,
		@NotBlank String authorizedParty,
		@PositiveOrZero long clockSkewSeconds,
		@Positive long recentAuthSeconds) {
}
