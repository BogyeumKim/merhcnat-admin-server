package com.app.demo.merchant.infrastructure.persistence;

import com.app.demo.merchant.domain.FeatureRules;
import com.app.demo.merchant.domain.FeatureState;
import com.app.demo.merchant.domain.MerchantFeature;
import com.app.demo.merchant.domain.PaymentType;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

/**
 * {@link com.app.demo.merchant.domain.policy.MerchantFeaturePolicy} 를 SQL 조건으로 옮긴 것(집계·목록 필터용).
 * 판단 순서(유형 → 정지 → 플래그)와 NULL 처리(정지·미사용으로 봄)를 정책과 똑같이 맞추고, 테스트로 결과가 같은지 확인한다.
 * 조각에는 상수와 결제 유형 코드(정수)만 들어가고 사용자 입력은 들어가지 않는다.
 */
@UtilityClass
class MerchantFeatureSql {

	private static final String ACTIVE = "use_flg = 0";
	private static final String SUSPENDED = "(use_flg IS NULL OR use_flg <> 0)";

	/** 이 기능·상태에 해당하는 가맹점 조건 */
	String condition(MerchantFeature feature, FeatureState state, FeatureRules rules) {
		String applicable = applicable(feature, rules);
		return switch (state) {
			case NOT_APPLICABLE -> "NOT " + applicable;
			case SUSPENDED -> "(" + applicable + " AND " + SUSPENDED + ")";
			case AVAILABLE -> "(" + applicable + " AND " + ACTIVE + " AND " + flagOn(feature) + ")";
			case UNAVAILABLE -> "(" + applicable + " AND " + ACTIVE + " AND NOT " + flagOn(feature) + ")";
		};
	}

	/** 이 기능이 있는 결제 유형인가(payment_type NULL 은 false 로 끝나도록 COALESCE) */
	String applicable(MerchantFeature feature, FeatureRules rules) {
		Set<PaymentType> types = rules.applicableTypes(feature);
		if (types.isEmpty()) {
			return "(1 = 0)";
		}
		String codes = types.stream().map(type -> String.valueOf(type.getCode())).sorted().collect(Collectors.joining(", "));
		return "(COALESCE(payment_type, -1) IN (" + codes + "))";
	}

	/** 기능 플래그가 켜져 있는가(0 만 사용, NULL 은 미사용) */
	private static String flagOn(MerchantFeature feature) {
		return switch (feature) {
			case SMS_REQUEST, KAKAO_REQUEST -> "(COALESCE(sms_flg, -1) = 0)";
			case KEYIN_REQUEST -> "(COALESCE(keyin_flg, -1) = 0)";
			case CASH_RECEIPT, CANCEL_REQUEST -> "(1 = 1)";
		};
	}

	/** 이용 중 조건(use_flg = 0) */
	String active() {
		return ACTIVE;
	}

	/** 정지 조건(use_flg ≠ 0·NULL) */
	String suspended() {
		return SUSPENDED;
	}
}
