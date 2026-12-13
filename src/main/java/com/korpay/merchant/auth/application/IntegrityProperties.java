package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.IntegrityErrorPolicy;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 기기 무결성 검증 설정 (prefix: auth.integrity). 값이 잘못되면 서버가 기동되지 않는다. 플랫폼별 값은 auth.integrity.android·ios */
@Validated
@ConfigurationProperties(prefix = "auth.integrity")
@Getter
@AllArgsConstructor
public class IntegrityProperties {

	/** OFF / AUDIT(기록만) / ENFORCE(차단). 로컬·개발 서버는 AUDIT, 운영은 ENFORCE */
	@NotNull
	private final IntegrityMode mode;

	/** nonce 유효시간. Play Integrity 토큰의 발급 시각도 이 창 안이어야 한다 */
	@Positive
	private final long nonceTtlSeconds;

	/** ENFORCE 에서 검증 서버 장애(ERROR)를 통과(ALLOW)시킬지 막을지(BLOCK) */
	@NotNull
	private final IntegrityErrorPolicy onVerifierError;
}
