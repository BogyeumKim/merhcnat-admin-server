package com.korpay.merchant.payment.domain.model;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 결제 요청을 보내는 경로. JSON 값은 소문자(sms | kakao) */
public enum PaymentChannel {
	/** 문자(SMS) 결제 요청 */
	@JsonProperty("sms")
	SMS,
	/** 카카오톡 결제 요청 */
	@JsonProperty("kakao")
	KAKAO
}
