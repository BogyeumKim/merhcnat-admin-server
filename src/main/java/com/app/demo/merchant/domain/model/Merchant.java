package com.app.demo.merchant.domain.model;

import org.jspecify.annotations.Nullable;

/**
 * 가맹점(merchant 테이블). 사업자번호(company_number)는 범위 조건에만 쓰고 담지 않는다(응답에 내보내지 않기 위해).
 * 플래그는 0 이 사용, 그 밖·NULL 은 미사용·정지다.
 */
public record Merchant(
		String merchantId,
		@Nullable String merchantName,
		@Nullable String gid,
		@Nullable String l1Vid,
		@Nullable String l2Vid,
		@Nullable String l3Vid,
		@Nullable Integer paymentType,
		@Nullable Integer useFlg,
		@Nullable Integer smsFlg,
		@Nullable Integer keyinFlg) {

	/** use_flg = 0 일 때만 이용 중. NULL 은 코드표에 없는 값이라 정지로 본다(막힌 가맹점이 열리지 않게) */
	public MerchantStatus status() {
		return useFlg != null && useFlg == 0 ? MerchantStatus.ACTIVE : MerchantStatus.SUSPENDED;
	}

	public boolean smsEnabled() {
		return smsFlg != null && smsFlg == 0;
	}

	public boolean keyinEnabled() {
		return keyinFlg != null && keyinFlg == 0;
	}
}
