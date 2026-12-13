package com.korpay.merchant.merchant.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 가맹점 목록 검색 조건. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantSearch {

	/** merchant_id 앞부분 또는 상호 일부(없으면 전체) */
	private final @Nullable String keyword;

	/** 가맹점 상태(없으면 전체) */
	private final @Nullable MerchantStatus status;

	/** 기능 상태로 거를 기능(featureState 와 함께) */
	private final @Nullable MerchantFeature feature;

	/** 기능 상태(feature 와 함께) */
	private final @Nullable FeatureState featureState;

	/** 0 부터 시작하는 페이지 */
	private final int page;

	/** 페이지 크기 */
	private final int size;

	public long offset() {
		return (long) page * size;
	}
}
