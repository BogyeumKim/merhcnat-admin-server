package com.korpay.merchant.merchant.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 가맹점 기능. key 는 API 의 필드 이름·필터 값이다(ex. smsRequest). */
@Getter
@RequiredArgsConstructor
public enum MerchantFeature {
	/** SMS 결제 요청(sms_flg) */
	SMS_REQUEST("smsRequest"),
	/** 카카오톡 결제 요청(sms_flg 를 같이 쓴다) */
	KAKAO_REQUEST("kakaoRequest"),
	/** 키인 결제(keyin_flg) */
	KEYIN_REQUEST("keyinRequest"),
	/** 현금영수증 발행 내역(간편결제는 자동 발행) */
	CASH_RECEIPT("cashReceipt"),
	/** 거래 취소 요청(단말기·키오스크는 단말기에서 바로 취소하므로 해당 없음, 플래그 없음) */
	CANCEL_REQUEST("cancelRequest");

	private final String key;

	public static Optional<MerchantFeature> fromKey(String key) {
		return Arrays.stream(values()).filter(feature -> feature.key.equals(key)).findFirst();
	}
}
