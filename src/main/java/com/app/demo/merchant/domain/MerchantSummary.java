package com.app.demo.merchant.domain;

import java.util.Map;

/**
 * 범위 안 가맹점 합계.
 *
 * @param totalCount  범위 안 전체 가맹점 수
 * @param activeCount 이용 중(use_flg = 0)인 가맹점 수
 * @param features    기능별 수(모든 기능이 들어 있다)
 */
public record MerchantSummary(long totalCount, long activeCount, Map<MerchantFeature, FeatureCount> features) {
}
