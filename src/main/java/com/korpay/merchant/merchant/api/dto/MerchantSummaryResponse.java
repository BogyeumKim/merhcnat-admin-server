package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.domain.model.MerchantSummary;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 그룹·대리점 계정의 가맹점 합계(GET /api/merchants/features/summary).
 * <ul>
 *   <li>totalCount: 범위 안 전체, activeCount: 이용 중</li>
 *   <li>features.{기능}.{available|unavailable|suspended|notApplicable}: 그 상태인 가맹점 수(기능마다 합 = totalCount)</li>
 * </ul>
 * 메뉴 표시(활성·흐림·숨김·정지 문구)는 클라이언트가 이 숫자로 정한다.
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
				.totalCount(summary.getTotalCount())
				.activeCount(summary.getActiveCount())
				.features(FeatureCountsResponse.from(summary.getFeatures()))
				.create();
	}
}
