package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.application.MerchantView;
import com.korpay.merchant.merchant.domain.model.Merchant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 가맹점(MID) 계정의 내 가맹점 기능 상태. 사업자번호는 담지 않는다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantFeaturesResponse {

	private final String merchantId;

	private final @Nullable String merchantName;

	/** active | suspended */
	private final String status;

	/** merchant.payment_type 코드(1 단말기, 2 키오스크, 3 키인결제, 4 온라인인증결제, 6 간편결제) */
	private final @Nullable Integer paymentType;

	private final FeaturesResponse features;

	public static MerchantFeaturesResponse from(MerchantView view) {
		Merchant merchant = view.getMerchant();
		return MerchantFeaturesResponse.with()
				.merchantId(merchant.getMerchantId())
				.merchantName(merchant.getMerchantName())
				.status(view.getStatus().getKey())
				.paymentType(merchant.getPaymentType())
				.features(FeaturesResponse.from(view.getFeatures()))
				.create();
	}
}
