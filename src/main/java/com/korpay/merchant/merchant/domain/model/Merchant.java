package com.korpay.merchant.merchant.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 가맹점(merchant 테이블). 사업자번호(company_number)는 범위 조건에만 쓰고 담지 않는다(응답에 내보내지 않기 위해).
 * 플래그는 0 이 사용, 그 밖·NULL 은 미사용·정지다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Merchant {

	private final String merchantId;
	private final @Nullable String merchantName;
	private final @Nullable String gid;
	private final @Nullable String l1Vid;
	private final @Nullable String l2Vid;
	private final @Nullable String l3Vid;
	private final @Nullable Integer paymentType;
	private final @Nullable Integer useFlg;
	private final @Nullable Integer smsFlg;
	private final @Nullable Integer keyinFlg;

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
