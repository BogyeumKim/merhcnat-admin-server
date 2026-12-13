package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.application.MerchantView;
import com.korpay.merchant.merchant.domain.model.Merchant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 가맹점 목록 한 줄. 상위 계층(gid, l1~l3 vid)은 대리점 → 가맹점 탐색용이고, 사업자번호는 담지 않는다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantItemResponse {

	private final String merchantId;

	private final @Nullable String merchantName;

	/** active | suspended */
	private final String status;

	private final @Nullable Integer paymentType;

	private final @Nullable String gid;

	private final @Nullable String l1Vid;

	private final @Nullable String l2Vid;

	private final @Nullable String l3Vid;

	private final FeaturesResponse features;

	public static MerchantItemResponse from(MerchantView view) {
		Merchant merchant = view.getMerchant();
		return MerchantItemResponse.with()
				.merchantId(merchant.getMerchantId())
				.merchantName(merchant.getMerchantName())
				.status(view.getStatus().getKey())
				.paymentType(merchant.getPaymentType())
				.gid(merchant.getGid())
				.l1Vid(merchant.getL1Vid())
				.l2Vid(merchant.getL2Vid())
				.l3Vid(merchant.getL3Vid())
				.features(FeaturesResponse.from(view.getFeatures()))
				.create();
	}
}
