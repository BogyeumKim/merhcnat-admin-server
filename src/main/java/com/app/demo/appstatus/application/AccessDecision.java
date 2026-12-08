package com.app.demo.appstatus.application;

import com.app.demo.appstatus.domain.model.MaintenanceWindow;
import com.app.demo.appstatus.domain.model.VersionRelease;

/** 점검·버전 입구(AppAccessFilter)의 판단 결과 */
public sealed interface AccessDecision {

	/** 통과 */
	record Allowed() implements AccessDecision {
	}

	/** 점검 중 → 503 MAINTENANCE */
	record UnderMaintenance(MaintenanceWindow window) implements AccessDecision {
	}

	/** 필수 버전 미만 → 403 UPDATE_REQUIRED */
	record UpdateRequired(VersionRelease required) implements AccessDecision {
	}

	/** 버전 헤더가 한쪽만 있거나 형식이 틀림 → 400 BAD_REQUEST */
	record InvalidClientHeaders() implements AccessDecision {
	}
}
