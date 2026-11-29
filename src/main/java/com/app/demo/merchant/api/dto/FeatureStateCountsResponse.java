package com.app.demo.merchant.api.dto;

import com.app.demo.merchant.domain.FeatureStateCounts;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 한 기능의 상태별 가맹점 수. 네 값의 합 = 최상위 totalCount(범위 안 전체).
 * 서버는 숫자만 준다. 메뉴를 활성·흐림·숨김·정지 문구 중 무엇으로 그릴지는 클라이언트가 정한다
 * (예: available ≥ 1 이면 활성, 전부 notApplicable 이면 숨김, 해당 가맹점이 모두 suspended 면 정지 문구, 그 밖에는 흐림).
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeatureStateCountsResponse {

	private final long available;

	private final long unavailable;

	private final long suspended;

	private final long notApplicable;

	public static FeatureStateCountsResponse from(FeatureStateCounts counts) {
		return FeatureStateCountsResponse.with()
				.available(counts.available())
				.unavailable(counts.unavailable())
				.suspended(counts.suspended())
				.notApplicable(counts.notApplicable())
				.create();
	}
}
