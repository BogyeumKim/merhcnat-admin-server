package com.app.demo.merchant.api.dto;

import com.app.demo.merchant.domain.MerchantSummary;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 그룹·대리점 계정의 가맹점 합계.
 * totalCount = 범위 안 전체 가맹점, activeCount = 이용 중, features.*.totalCount = 그 기능이 있는 결제 유형의 가맹점(정지·미사용 포함),
 * features.*.availableCount = 지금 쓸 수 있는 가맹점.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantSummaryResponse {

	private final long totalCount;

	private final long activeCount;

	private final FeatureCountsResponse features;

	public static MerchantSummaryResponse from(MerchantSummary summary) {
		return MerchantSummaryResponse.with()
				.totalCount(summary.totalCount())
				.activeCount(summary.activeCount())
				.features(FeatureCountsResponse.from(summary.features()))
				.create();
	}
}
