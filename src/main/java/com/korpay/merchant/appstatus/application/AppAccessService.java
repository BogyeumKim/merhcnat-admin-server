package com.korpay.merchant.appstatus.application;

import com.korpay.merchant.appstatus.domain.model.AppPlatform;
import com.korpay.merchant.appstatus.domain.model.AppStatus;
import com.korpay.merchant.appstatus.domain.model.AppVersion;
import com.korpay.merchant.appstatus.domain.model.MaintenanceWindow;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 점검·버전 입구 판단 순서: 점검 기간(버전보다 우선 — 업데이트해도 못 쓴다) → 버전 헤더 둘 다 없음 통과(기존 클라이언트 호환)
 * → 한쪽만·형식 오류 400 → 적용 중 필수 버전 미만 403 UPDATE_REQUIRED.
 */
@Service
@RequiredArgsConstructor
public class AppAccessService {

	private final AppStatusSnapshot snapshot;
	private final Clock clock;

	public AccessDecision decide(boolean maintenanceApplies, @Nullable String platformHeader, @Nullable String versionHeader) {
		AppStatus status = snapshot.current();
		LocalDateTime now = LocalDateTime.now(clock);
		Optional<MaintenanceWindow> maintenance = maintenanceApplies
				? status.activeMaintenance(now)
				: Optional.empty();
		if (maintenance.isPresent()) {
			return new AccessDecision.UnderMaintenance(maintenance.get());
		}
		if (platformHeader == null && versionHeader == null) {
			return AccessDecision.Allowed.INSTANCE;
		}
		if (platformHeader == null || versionHeader == null) {
			return AccessDecision.InvalidClientHeaders.INSTANCE;
		}
		Optional<AppPlatform> platform = AppPlatform.parse(platformHeader);
		Optional<AppVersion> version = AppVersion.parse(versionHeader);
		if (platform.isEmpty() || version.isEmpty()) {
			return AccessDecision.InvalidClientHeaders.INSTANCE;
		}
		return status.requiredVersion(platform.get(), now)
				.filter(required -> version.get().isLowerThan(required.getVersion()))
				.<AccessDecision>map(AccessDecision.UpdateRequired::new)
				.orElse(AccessDecision.Allowed.INSTANCE);
	}
}
