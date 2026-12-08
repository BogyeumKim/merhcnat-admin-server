package com.app.demo.merchant.domain.model;

import org.jspecify.annotations.Nullable;

/**
 * 가맹점 목록 검색 조건.
 *
 * @param keyword      merchant_id 앞부분 또는 상호 일부(없으면 전체)
 * @param status       가맹점 상태(없으면 전체)
 * @param feature      기능 상태로 거를 기능(featureState 와 함께)
 * @param featureState 기능 상태(feature 와 함께)
 * @param page         0 부터 시작하는 페이지
 * @param size         페이지 크기
 */
public record MerchantSearch(
		@Nullable String keyword,
		@Nullable MerchantStatus status,
		@Nullable MerchantFeature feature,
		@Nullable FeatureState featureState,
		int page,
		int size) {

	public long offset() {
		return (long) page * size;
	}
}
