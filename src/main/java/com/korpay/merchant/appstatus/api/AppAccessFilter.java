package com.korpay.merchant.appstatus.api;

import com.korpay.merchant.appstatus.api.dto.MaintenanceData;
import com.korpay.merchant.appstatus.api.dto.UpdateRequiredData;
import com.korpay.merchant.appstatus.application.AccessDecision;
import com.korpay.merchant.appstatus.application.AppAccessService;
import com.korpay.merchant.appstatus.application.AppStatusProperties;
import com.korpay.merchant.appstatus.domain.exception.AppStatusErrorCode;
import com.korpay.merchant.appstatus.domain.model.MaintenanceWindow;
import com.korpay.merchant.appstatus.domain.model.VersionRelease;
import com.korpay.merchant.support.api.ErrorResponseWriter;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.LogSafe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * 모든 /api 요청의 입구: 점검 기간이면 503 MAINTENANCE, 필수 버전 미만이면 403 UPDATE_REQUIRED.
 * 본문 크기 제한 다음, 감사·보안 필터보다 먼저 실행한다. 경로는 디코드된 내부 경로로 본다(인코딩 우회 방지).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
@RequiredArgsConstructor
public class AppAccessFilter extends OncePerRequestFilter {

	static final String VERSION_HEADER = "X-App-Version";
	static final String PLATFORM_HEADER = "X-App-Platform";

	private final AppAccessService access;
	private final AppStatusProperties properties;
	private final ErrorResponseWriter writer;
	private final Clock clock;

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !path(request).startsWith("/api/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean maintenanceApplies = path(request).startsWith(properties.getMaintenancePathPrefix());
		String platformHeader = request.getHeader(PLATFORM_HEADER);
		String versionHeader = request.getHeader(VERSION_HEADER);
		AccessDecision decision = access.decide(maintenanceApplies, platformHeader, versionHeader);
		switch (decision) {
			case AccessDecision.Allowed _ -> chain.doFilter(request, response);
			case AccessDecision.UnderMaintenance maintenance -> writeMaintenance(response, maintenance.getWindow());
			case AccessDecision.UpdateRequired update -> writeUpdateRequired(response, update.getRequired());
			case AccessDecision.InvalidClientHeaders _ -> {
				log.warn("[{}] {} - invalid app version headers", CommonErrorCode.INVALID_INPUT.getCode(), LogSafe.target(request));
				writer.write(response, CommonErrorCode.INVALID_INPUT);
			}
		}
	}

	/** 디코드되고 컨텍스트 경로를 뺀 경로 (컨트롤러 매핑과 같은 기준) */
	private static String path(HttpServletRequest request) {
		return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
	}

	private void writeMaintenance(HttpServletResponse response, MaintenanceWindow window) throws IOException {
		MaintenanceData data = MaintenanceData.with()
				.startedAt(isoWithOffset(window.getFrom()))
				.endsAt(isoWithOffset(window.getTo()))
				.create();
		writer.write(response, AppStatusErrorCode.MAINTENANCE, AppStatusErrorCode.MAINTENANCE.getMessage(), data);
	}

	private void writeUpdateRequired(HttpServletResponse response, VersionRelease required) throws IOException {
		UpdateRequiredData data = UpdateRequiredData.with()
				.minAppVersion(required.getVersion().asText())
				.create();
		writer.write(response, AppStatusErrorCode.UPDATE_REQUIRED, AppStatusErrorCode.UPDATE_REQUIRED.getMessage(), data);
	}

	private String isoWithOffset(LocalDateTime time) {
		return time.atZone(clock.getZone()).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
	}
}
