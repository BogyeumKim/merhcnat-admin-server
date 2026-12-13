package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 기능별 상태: available | unavailable | suspended | notApplicable */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeaturesResponse {

	private final String smsRequest;

	private final String kakaoRequest;

	private final String keyinRequest;

	private final String cashReceipt;

	private final String cancelRequest;

	public static FeaturesResponse from(Map<MerchantFeature, FeatureState> states) {
		return FeaturesResponse.with()
				.smsRequest(key(states, MerchantFeature.SMS_REQUEST))
				.kakaoRequest(key(states, MerchantFeature.KAKAO_REQUEST))
				.keyinRequest(key(states, MerchantFeature.KEYIN_REQUEST))
				.cashReceipt(key(states, MerchantFeature.CASH_RECEIPT))
				.cancelRequest(key(states, MerchantFeature.CANCEL_REQUEST))
				.create();
	}

	/** 정책이 모든 기능의 상태를 채운다 */
	private static String key(Map<MerchantFeature, FeatureState> states, MerchantFeature feature) {
		return Objects.requireNonNull(states.get(feature), feature.getKey()).getKey();
	}
}
