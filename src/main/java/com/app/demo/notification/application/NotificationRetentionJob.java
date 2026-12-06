package com.app.demo.notification.application;

import com.app.demo.notification.config.NotificationProperties;
import com.app.demo.notification.domain.NotificationRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 알림 보관 기간 정리: 매일 한 번(notification.cleanup-cron) 보관 기간이 지난 행을 묶음 DELETE 로 지운다.
 * 조건이 "기준 시각보다 오래된 행"뿐이라 여러 인스턴스가 동시에 돌아도 결과가 같다(멱등).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationRetentionJob {

	private final NotificationRepository notifications;
	private final NotificationProperties properties;
	private final Clock clock;

	@Scheduled(cron = "${notification.cleanup-cron}", zone = "${app.time-zone}")
	public void purgeExpired() {
		LocalDateTime before = LocalDateTime.now(clock).minusDays(properties.retentionDays());
		int batchSize = properties.cleanupBatchSize();
		long total = 0;
		int deleted;
		do {
			deleted = notifications.deleteOlderThan(before, batchSize);
			total += deleted;
		} while (deleted == batchSize);
		log.info("Notification retention purge: deleted={} before={}", total, before);
	}
}
