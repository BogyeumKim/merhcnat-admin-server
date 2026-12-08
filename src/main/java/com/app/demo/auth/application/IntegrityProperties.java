package com.app.demo.auth.application;

import com.app.demo.auth.domain.model.IntegrityMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 기기 무결성 검증 설정 (prefix: auth.integrity). 값이 잘못되면 서버가 기동되지 않는다.
 *
 * @param mode            OFF / AUDIT(기록만) / ENFORCE(차단). 개발·에뮬레이터는 AUDIT 로 둔다
 * @param nonceTtlSeconds nonce 유효시간
 */
@Validated
@ConfigurationProperties(prefix = "auth.integrity")
public record IntegrityProperties(
		@NotNull IntegrityMode mode,
		@Positive long nonceTtlSeconds) {
}
