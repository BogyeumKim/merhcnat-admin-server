package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantSearch;
import com.korpay.merchant.merchant.domain.model.MerchantStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 가맹점 목록 검색(쿼리 파라미터). 값은 API 문자열(smsRequest, available, active …)로 받고 toCommand 에서 enum 으로 바꾼다.
 * feature 와 featureState 는 함께 보내야 한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantSearchRequest {

	static final int DEFAULT_SIZE = 20;
	static final int MAX_SIZE = 50;

	/** merchant_id 앞부분 또는 상호 일부(빈 값은 조건 없음) */
	@Size(max = 50)
	private final @Nullable String keyword;

	@Pattern(regexp = "active|suspended")
	private final @Nullable String status;

	@Pattern(regexp = "smsRequest|kakaoRequest|keyinRequest|cashReceipt|cancelRequest")
	private final @Nullable String feature;

	@Pattern(regexp = "available|unavailable|suspended|notApplicable")
	private final @Nullable String featureState;

	/** 0 부터 */
	@Min(0)
	@Max(10_000)
	private final @Nullable Integer page;

	@Min(1)
	@Max(MAX_SIZE)
	private final @Nullable Integer size;

	/** feature 와 featureState 는 둘 다 보내거나 둘 다 빼야 한다 */
	@AssertTrue
	public boolean isFeatureFilterComplete() {
		return (feature == null) == (featureState == null);
	}

	public MerchantSearch toCommand() {
		String trimmed = keyword == null || keyword.isBlank() ? null : keyword.trim();
		return MerchantSearch.with()
				.keyword(trimmed)
				.status(status == null ? null : MerchantStatus.fromKey(status).orElse(null))
				.feature(feature == null ? null : MerchantFeature.fromKey(feature).orElse(null))
				.featureState(featureState == null ? null : FeatureState.fromKey(featureState).orElse(null))
				.page(page == null ? 0 : page)
				.size(size == null ? DEFAULT_SIZE : size)
				.create();
	}
}
