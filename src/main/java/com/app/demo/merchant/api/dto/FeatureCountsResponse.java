package com.app.demo.merchant.api.dto;

import com.app.demo.merchant.domain.FeatureCount;
import com.app.demo.merchant.domain.MerchantFeature;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 기능별 가맹점 수 묶음 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeatureCountsResponse {

	private final FeatureCountResponse smsRequest;

	private final FeatureCountResponse kakaoRequest;

	private final FeatureCountResponse keyinRequest;

	private final FeatureCountResponse cashReceipt;

	public static FeatureCountsResponse from(Map<MerchantFeature, FeatureCount> counts) {
		return FeatureCountsResponse.with()
				.smsRequest(count(counts, MerchantFeature.SMS_REQUEST))
				.kakaoRequest(count(counts, MerchantFeature.KAKAO_REQUEST))
				.keyinRequest(count(counts, MerchantFeature.KEYIN_REQUEST))
				.cashReceipt(count(counts, MerchantFeature.CASH_RECEIPT))
				.create();
	}

	/** 합계에는 모든 기능이 들어 있다 */
	private static FeatureCountResponse count(Map<MerchantFeature, FeatureCount> counts, MerchantFeature feature) {
		return FeatureCountResponse.from(Objects.requireNonNull(counts.get(feature), feature.getKey()));
	}
}
