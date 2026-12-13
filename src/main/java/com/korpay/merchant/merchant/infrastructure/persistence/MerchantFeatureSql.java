package com.korpay.merchant.merchant.infrastructure.persistence;

import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.PaymentType;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

/**
 * 기능 상태 정책({@link com.korpay.merchant.merchant.domain.policy.MerchantFeaturePolicy})을 옮긴 SQL 조건(집계·목록 필터용).
 * 판단 순서(유형 → 정지 → 플래그)와 NULL 처리를 정책과 같게 둔다(MerchantRepositoryImplTest 가 전 조합 비교).
 * 조각에는 상수와 결제 유형 코드만 들어간다(사용자 입력 없음).
 */
@UtilityClass
class MerchantFeatureSql {

	/** 이용 중(use_flg = 0) */
	static final String ACTIVE = "use_flg = 0";
	/** 정지(use_flg ≠ 0·NULL) */
	static final String SUSPENDED = "(use_flg IS NULL OR use_flg <> 0)";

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
}
