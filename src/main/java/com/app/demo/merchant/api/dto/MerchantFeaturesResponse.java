package com.app.demo.merchant.api.dto;

import com.app.demo.global.config.SupportProperties;
import com.app.demo.merchant.application.MerchantView;
import com.app.demo.merchant.domain.Merchant;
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

	/** 고객 지원 안내(카카오톡 상담 주소) */
	private final SupportResponse support;

	public static MerchantFeaturesResponse from(MerchantView view, SupportProperties support) {
		Merchant merchant = view.merchant();
		return MerchantFeaturesResponse.with()
				.merchantId(merchant.merchantId())
				.merchantName(merchant.merchantName())
				.status(view.status().getKey())
				.paymentType(merchant.paymentType())
				.features(FeaturesResponse.from(view.features()))
				.support(SupportResponse.from(support))
				.create();
	}
}
