package com.app.demo.notification.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 알림함 설정 (prefix: notification).
 *
 * @param retentionDays    보관 일수. 지난 알림은 조회에서 빠지고 정리 작업이 지운다
 * @param cleanupCron      보관 기간 정리 작업 시각(app.time-zone 기준 cron)
 * @param cleanupBatchSize 정리 작업이 DELETE 한 번에 지우는 최대 행 수(잠금 시간을 짧게)
 */
@Validated
@ConfigurationProperties(prefix = "notification")
public record NotificationProperties(
		@Min(1) @Max(3650) int retentionDays,
		@NotBlank String cleanupCron,
		@Min(1) @Max(10_000) int cleanupBatchSize) {
}
