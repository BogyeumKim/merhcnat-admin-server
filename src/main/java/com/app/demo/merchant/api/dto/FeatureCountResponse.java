package com.app.demo.merchant.api.dto;

import com.app.demo.merchant.domain.FeatureCount;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 기능별 가맹점 수. totalCount 는 이 기능이 있는 결제 유형의 가맹점 수(notApplicable 제외, 정지·미사용 포함) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeatureCountResponse {

	private final long availableCount;

	private final long totalCount;

	public static FeatureCountResponse from(FeatureCount count) {
		return FeatureCountResponse.with()
				.availableCount(count.availableCount())
				.totalCount(count.totalCount())
				.create();
	}
}
