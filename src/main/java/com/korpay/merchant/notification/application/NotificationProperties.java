package com.korpay.merchant.notification.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 알림함 설정 (prefix: notification). */
@Validated
@ConfigurationProperties(prefix = "notification")
@Getter
@AllArgsConstructor
public class NotificationProperties {

	/** 보관 일수. 지난 알림은 조회에서 빠지고 정리 작업이 지운다 */
	@Min(1)
	@Max(3650)
	private final int retentionDays;

	/** 보관 기간 정리 작업 시각(app.time-zone 기준 cron) */
	@NotBlank
	private final String cleanupCron;

	/** 정리 작업이 DELETE 한 번에 지우는 최대 행 수(잠금 시간을 짧게) */
	@Min(1)
	@Max(10_000)
	private final int cleanupBatchSize;
}
