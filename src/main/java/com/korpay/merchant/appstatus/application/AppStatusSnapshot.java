package com.korpay.merchant.appstatus.application;

import com.korpay.merchant.appstatus.domain.model.AppStatus;
import com.korpay.merchant.appstatus.domain.model.MaintenanceWindow;
import com.korpay.merchant.appstatus.domain.model.VersionRelease;
import com.korpay.merchant.appstatus.domain.repository.AppStatusRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 점검 기간·필수 버전의 메모리 스냅샷(요청마다 DB 를 읽지 않고 10초마다 다시 읽음).
 * 진행 중 + 예약분을 읽어 두고 요청 시각으로 판단하므로 예약 시각 정각에 반영된다(행 추가·수정만 최대 10초 지연).
 * 다시 읽기 실패 시 마지막 값을 유지(WARN 한 번), 기동 직후 읽기 전에는 "점검 없음·버전 제한 없음".
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppStatusSnapshot {

	private final AppStatusRepository repository;
	private final Clock clock;

	private volatile AppStatus current = AppStatus.open();
	private volatile boolean refreshFailing;

	public AppStatus current() {
		return current;
	}

	@Scheduled(fixedDelayString = "${app-status.refresh-millis:10000}")
	public void refresh() {
		try {
			AppStatus next = load(LocalDateTime.now(clock));
			logScheduleChange(current, next);
			current = next;
			if (refreshFailing) {
				refreshFailing = false;
				log.info("[APP_STATUS] 상태 다시 읽기 복구");
			}
		} catch (DataAccessException e) {
			if (!refreshFailing) {
				refreshFailing = true;
				log.warn("[APP_STATUS] 상태 다시 읽기 실패, 마지막 값을 유지합니다 - {}", e.getClass().getSimpleName());
			}
		}
	}

	private AppStatus load(LocalDateTime now) {
		List<MaintenanceWindow> windows = repository.findEnabledMaintenanceWindowsEndingAfter(now);
		List<VersionRelease> releases = repository.findEnabledVersionReleasesFrom(now);
		return AppStatus.of(windows, releases);
	}

	/** 점검 일정(진행 중 + 예약) 건수가 바뀔 때만 한 줄 남긴다 */
	private static void logScheduleChange(AppStatus before, AppStatus after) {
		int was = before.getMaintenanceWindows().size();
		int now = after.getMaintenanceWindows().size();
		if (was != now) {
			log.info("[APP_STATUS] 남은 점검 일정 {}건", now);
		}
	}
}
