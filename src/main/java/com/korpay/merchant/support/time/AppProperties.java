package com.korpay.merchant.support.time;

import jakarta.validation.constraints.NotNull;
import java.time.ZoneId;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 애플리케이션 공통 설정 (prefix: app). */
@Validated
@ConfigurationProperties(prefix = "app")
@Getter
@AllArgsConstructor
public class AppProperties {

	/** 서버 시각({@link java.time.Clock})의 시간대. DB 접속 URL 의 serverTimezone 도 같은 값(${app.time-zone})을 쓴다 */
	@NotNull
	private final ZoneId timeZone;
}
