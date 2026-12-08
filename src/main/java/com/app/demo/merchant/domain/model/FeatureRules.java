package com.app.demo.merchant.domain.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * 기능별로 그 기능이 있는 결제 유형. 정책(판단)과 SQL 조건(집계·필터)이 모두 이 값을 쓴다.
 * 단말기·키오스크는 설정과 관계없이 결제 요청 기능에서 항상 빠진다.
 * <ul>
 *   <li>SMS·카카오 요청: 설정값(지금 SMS = 키인결제, 카카오 = 온라인인증결제. 추후 키인·온라인·간편 모두로 확장 예정)</li>
 *   <li>키인 요청: 단말기·키오스크를 뺀 모든 유형</li>
 *   <li>현금영수증: 간편결제(자동 발행)만</li>
 *   <li>거래 취소 요청: 단말기·키오스크를 뺀 모든 유형(단말기·키오스크는 단말기에서 바로 취소)</li>
 * </ul>
 */
public record FeatureRules(Set<PaymentType> smsPaymentTypes, Set<PaymentType> kakaoPaymentTypes) {

	public FeatureRules {
		smsPaymentTypes = requestTypesOnly(smsPaymentTypes);
		kakaoPaymentTypes = requestTypesOnly(kakaoPaymentTypes);
	}

	/** 이 기능이 있는 결제 유형 */
	public Set<PaymentType> applicableTypes(MerchantFeature feature) {
		return switch (feature) {
			case SMS_REQUEST -> smsPaymentTypes;
			case KAKAO_REQUEST -> kakaoPaymentTypes;
			case KEYIN_REQUEST, CANCEL_REQUEST -> requestTypesOnly(EnumSet.allOf(PaymentType.class));
			case CASH_RECEIPT -> EnumSet.of(PaymentType.EASY_PAY);
		};
	}

	/** 단말기·키오스크를 뺀다(설정 실수로 넣어도 열리지 않게) */
	private static Set<PaymentType> requestTypesOnly(Set<PaymentType> types) {
		EnumSet<PaymentType> result = EnumSet.noneOf(PaymentType.class);
		types.stream().filter(PaymentType::supportsPaymentRequest).forEach(result::add);
		return Set.copyOf(result);
	}
}
