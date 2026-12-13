package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.domain.model.FeatureStateCounts;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 한 기능의 상태별 가맹점 수(네 값의 합 = 최상위 totalCount). 메뉴를 어떻게 그릴지는 클라이언트가 정한다. */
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
				.available(counts.getAvailable())
				.unavailable(counts.getUnavailable())
				.suspended(counts.getSuspended())
				.notApplicable(counts.getNotApplicable())
				.create();
	}
}
