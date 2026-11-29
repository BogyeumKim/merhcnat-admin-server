package com.app.demo.merchant.domain;

/**
 * 기능별 가맹점 수.
 *
 * @param availableCount 기능을 지금 쓸 수 있는(available) 가맹점 수
 * @param totalCount     이 기능이 있는 결제 유형의 가맹점 수(notApplicable 제외, 정지·미사용 포함)
 */
public record FeatureCount(long availableCount, long totalCount) {
}
