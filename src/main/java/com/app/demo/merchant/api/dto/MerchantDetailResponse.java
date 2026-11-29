package com.app.demo.merchant.api.dto;

import com.app.demo.merchant.application.MerchantView;
import com.app.demo.merchant.domain.Merchant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 가맹점 상세(전체메뉴 "가맹점 정보"). 사업자번호와 상위 계층 ID 는 담지 않는다.
 * settlement(정산 정보)는 출처가 정해지지 않아 지금은 항상 null 이다(응답의 null 필드는 생략되므로 키가 없다).
 * 나중에 {@code {cycleDays, account: {bankName, last4}}} 로 채운다. 웹은 null·없음을 같게 처리한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantDetailResponse {

	private final String merchantId;

	private final @Nullable String merchantName;

	/** active | suspended */
	private final String status;

	/** merchant.payment_type 코드(1 단말기, 2 키오스크, 3 키인결제, 4 온라인인증결제, 6 간편결제) */
	private final @Nullable Integer paymentType;

	private final FeaturesResponse features;

	/** 정산 정보. 출처 미정이라 항상 null(추후 {@link SettlementResponse}) */
	private final @Nullable SettlementResponse settlement;

	public static MerchantDetailResponse from(MerchantView view) {
		Merchant merchant = view.merchant();
		return MerchantDetailResponse.with()
				.merchantId(merchant.merchantId())
				.merchantName(merchant.merchantName())
				.status(view.status().getKey())
				.paymentType(merchant.paymentType())
				.features(FeaturesResponse.from(view.features()))
				.settlement(null)
				.create();
	}
}
