package com.korpay.merchant.merchant.domain.policy;

import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantStatus;
import com.korpay.merchant.merchant.domain.model.PaymentType;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * 가맹점 기능 상태 판단(서버 한 곳). 판단 순서:
 * <ol>
 *   <li>결제 유형에 없는 기능(유형 NULL·미정의 포함) → notApplicable. 단말기·키오스크의 결제 요청 기능은 항상 여기.
 *       정지 가맹점이어도 없는 기능은 메뉴 자체를 숨겨야 하므로 정지보다 먼저 본다.</li>
 *   <li>가맹점 정지(use_flg ≠ 0·NULL) → suspended</li>
 *   <li>기능 플래그(SMS·카카오 = sms_flg, 키인 = keyin_flg) ≠ 0·NULL → unavailable, 0 → available.
 *       현금영수증·거래 취소 요청은 플래그가 없어 available.</li>
 * </ol>
 * 집계·목록 필터의 SQL 조건(MerchantFeatureSql)도 같은 순서를 따르고, 테스트로 결과가 같은지 확인한다.
 */
@UtilityClass
public class MerchantFeaturePolicy {

	/** ex) (KEYIN 유형, sms_flg=0, use_flg=0, SMS_REQUEST) → AVAILABLE, (TERMINAL, SMS_REQUEST) → NOT_APPLICABLE */
	public FeatureState stateOf(Merchant merchant, MerchantFeature feature, FeatureRules rules) {
		Optional<PaymentType> type = PaymentType.fromCode(merchant.getPaymentType());
		if (type.isEmpty() || !rules.applicableTypes(feature).contains(type.get())) {
			return FeatureState.NOT_APPLICABLE;
		}
		if (merchant.status() == MerchantStatus.SUSPENDED) {
			return FeatureState.SUSPENDED;
		}
		return flagEnabled(merchant, feature) ? FeatureState.AVAILABLE : FeatureState.UNAVAILABLE;
	}

	/** 모든 기능의 상태 */
	public Map<MerchantFeature, FeatureState> statesOf(Merchant merchant, FeatureRules rules) {
		Map<MerchantFeature, FeatureState> states = new EnumMap<>(MerchantFeature.class);
		for (MerchantFeature feature : MerchantFeature.values()) {
			states.put(feature, stateOf(merchant, feature, rules));
		}
		return states;
	}

	private static boolean flagEnabled(Merchant merchant, MerchantFeature feature) {
		return switch (feature) {
			case SMS_REQUEST, KAKAO_REQUEST -> merchant.smsEnabled();
			case KEYIN_REQUEST -> merchant.keyinEnabled();
			case CASH_RECEIPT, CANCEL_REQUEST -> true;
		};
	}
}
