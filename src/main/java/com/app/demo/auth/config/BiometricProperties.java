package com.app.demo.auth.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 생체(기기 키 서명) 로그인 설정 (prefix: auth.biometric). 값이 잘못되면 서버가 기동되지 않는다.
 *
 * @param challengeTtlSeconds 서명할 챌린지의 유효시간(초). 생체 확인 창을 띄우고 서명하는 데 충분한 짧은 시간
 */
@Validated
@ConfigurationProperties(prefix = "auth.biometric")
public record BiometricProperties(@Positive long challengeTtlSeconds) {
}
