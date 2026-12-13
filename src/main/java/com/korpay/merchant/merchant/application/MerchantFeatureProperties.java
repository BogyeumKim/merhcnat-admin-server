package com.korpay.merchant.merchant.application;

import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.PaymentType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.EnumSet;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 가맹점 기능 설정 (prefix: merchant.features). 결제 요청 기능이 있는 결제 유형 코드(merchant.payment_type).
 * 단말기(1)·키오스크(2)는 여기에 넣어도 무시된다(FeatureRules 가 항상 뺀다).
 */
@Validated
@ConfigurationProperties(prefix = "merchant.features")
@Getter
@AllArgsConstructor
public class MerchantFeatureProperties {

	/** SMS 결제 요청이 있는 결제 유형 */
	@NotNull
	private final Set<Integer> smsPaymentTypes;

	/** 카카오톡 결제 요청이 있는 결제 유형 */
	@NotNull
	private final Set<Integer> kakaoPaymentTypes;

	/** 코드표에 없는 결제 유형이 있으면 기동을 막는다(오타가 조용히 무시되지 않게) */
	@AssertTrue(message = "merchant.features 에 코드표에 없는 결제 유형이 있습니다(1·2·3·4·6)")
	public boolean isKnownPaymentTypes() {
		return smsPaymentTypes.stream().allMatch(code -> PaymentType.fromCode(code).isPresent())
				&& kakaoPaymentTypes.stream().allMatch(code -> PaymentType.fromCode(code).isPresent());
	}

	public FeatureRules toRules() {
		return FeatureRules.of(toTypes(smsPaymentTypes), toTypes(kakaoPaymentTypes));
	}

	private static Set<PaymentType> toTypes(Set<Integer> codes) {
		EnumSet<PaymentType> types = EnumSet.noneOf(PaymentType.class);
		codes.forEach(code -> PaymentType.fromCode(code).ifPresent(types::add));
		return types;
	}
}
