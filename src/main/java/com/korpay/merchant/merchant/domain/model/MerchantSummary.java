package com.korpay.merchant.merchant.domain.model;

import java.util.Map;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 범위 안 가맹점 합계. */
@Getter
@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
public class MerchantSummary {

	/** 범위 안 전체 가맹점 수(각 기능의 상태별 수를 모두 더한 값과 같다) */
	private final long totalCount;

	/** 이용 중(use_flg = 0)인 가맹점 수 */
	private final long activeCount;

	/** 기능별 상태별 가맹점 수(모든 기능이 들어 있다) */
	private final Map<MerchantFeature, FeatureStateCounts> features;
}
