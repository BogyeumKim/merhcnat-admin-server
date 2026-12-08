package com.app.demo.merchant.domain.model;

import java.util.Map;

/**
 * 범위 안 가맹점 합계.
 *
 * @param totalCount  범위 안 전체 가맹점 수(각 기능의 상태별 수를 모두 더한 값과 같다)
 * @param activeCount 이용 중(use_flg = 0)인 가맹점 수
 * @param features    기능별 상태별 가맹점 수(모든 기능이 들어 있다)
 */
public record MerchantSummary(long totalCount, long activeCount, Map<MerchantFeature, FeatureStateCounts> features) {
}
