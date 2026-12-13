package com.korpay.merchant.appstatus.application;

import com.korpay.merchant.appstatus.domain.model.MaintenanceWindow;
import com.korpay.merchant.appstatus.domain.model.VersionRelease;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 점검·버전 입구(AppAccessFilter)의 판단 결과 */
public sealed interface AccessDecision {

	/** 통과 */
	final class Allowed implements AccessDecision {
		public static final Allowed INSTANCE = new Allowed();

		private Allowed() {
		}
	}

	/** 점검 중 → 503 MAINTENANCE */
	@Getter
	@AllArgsConstructor
	final class UnderMaintenance implements AccessDecision {
		private final MaintenanceWindow window;
	}

	/** 필수 버전 미만 → 403 UPDATE_REQUIRED */
	@Getter
	@AllArgsConstructor
	final class UpdateRequired implements AccessDecision {
		private final VersionRelease required;
	}

	/** 버전 헤더가 한쪽만 있거나 형식이 틀림 → 400 BAD_REQUEST */
	final class InvalidClientHeaders implements AccessDecision {
		public static final InvalidClientHeaders INSTANCE = new InvalidClientHeaders();

		private InvalidClientHeaders() {
		}
	}
}
