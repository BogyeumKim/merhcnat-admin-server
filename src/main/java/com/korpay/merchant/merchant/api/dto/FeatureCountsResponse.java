package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.domain.model.FeatureStateCounts;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 기능별 상태별 가맹점 수 묶음 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeatureCountsResponse {

	private final FeatureStateCountsResponse smsRequest;

	private final FeatureStateCountsResponse kakaoRequest;

	private final FeatureStateCountsResponse keyinRequest;

	private final FeatureStateCountsResponse cashReceipt;

	private final FeatureStateCountsResponse cancelRequest;

	public static FeatureCountsResponse from(Map<MerchantFeature, FeatureStateCounts> counts) {
		return FeatureCountsResponse.with()
				.smsRequest(count(counts, MerchantFeature.SMS_REQUEST))
				.kakaoRequest(count(counts, MerchantFeature.KAKAO_REQUEST))
				.keyinRequest(count(counts, MerchantFeature.KEYIN_REQUEST))
				.cashReceipt(count(counts, MerchantFeature.CASH_RECEIPT))
				.cancelRequest(count(counts, MerchantFeature.CANCEL_REQUEST))
				.create();
	}

	/** 합계에는 모든 기능이 들어 있다 */
	private static FeatureStateCountsResponse count(Map<MerchantFeature, FeatureStateCounts> counts, MerchantFeature feature) {
		return FeatureStateCountsResponse.from(Objects.requireNonNull(counts.get(feature), feature.getKey()));
	}
}
