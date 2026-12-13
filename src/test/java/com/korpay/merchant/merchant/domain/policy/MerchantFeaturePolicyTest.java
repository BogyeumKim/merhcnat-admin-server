package com.korpay.merchant.merchant.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantStatus;
import com.korpay.merchant.merchant.domain.model.PaymentType;
import java.util.EnumSet;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MerchantFeaturePolicyTest {

	/** 지금 설정: SMS = 키인결제(3), 카카오 = 온라인인증결제(4) */
	private static final FeatureRules RULES = FeatureRules.of(EnumSet.of(PaymentType.KEYIN), EnumSet.of(PaymentType.ONLINE_AUTH));

	@Test
	@DisplayName("단말기·키오스크는 플래그·정지와 무관하게 결제 요청 기능(SMS·카카오·키인)이 모두 notApplicable")
	void terminalAndKioskNeverHavePaymentRequests() {
		for (int type : new int[] {1, 2}) {
			for (Integer use : new Integer[] {0, 1, null}) {
				Map<MerchantFeature, FeatureState> states = MerchantFeaturePolicy.statesOf(merchant(type, 0, 0, use), RULES);
				assertThat(states.get(MerchantFeature.SMS_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
				assertThat(states.get(MerchantFeature.KAKAO_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
				assertThat(states.get(MerchantFeature.KEYIN_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
				assertThat(states.get(MerchantFeature.CASH_RECEIPT)).isEqualTo(FeatureState.NOT_APPLICABLE);
				assertThat(states.get(MerchantFeature.CANCEL_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE); // 단말기에서 바로 취소
			}
		}
	}

	@Test
	@DisplayName("설정에 단말기·키오스크를 넣어도 결제 요청 기능은 열리지 않는다")
	void terminalIgnoredEvenIfConfigured() {
		FeatureRules wide = FeatureRules.of(EnumSet.allOf(PaymentType.class), EnumSet.allOf(PaymentType.class));
		assertThat(MerchantFeaturePolicy.stateOf(merchant(1, 0, 0, 0), MerchantFeature.SMS_REQUEST, wide))
				.isEqualTo(FeatureState.NOT_APPLICABLE);
		assertThat(MerchantFeaturePolicy.stateOf(merchant(2, 0, 0, 0), MerchantFeature.KAKAO_REQUEST, wide))
				.isEqualTo(FeatureState.NOT_APPLICABLE);
	}

	@Test
	@DisplayName("SMS 는 설정 유형(3)에서 sms_flg 로, 카카오는 설정 유형(4)에서 sms_flg 로 판단")
	void smsAndKakaoFollowConfiguredTypesAndSmsFlag() {
		assertThat(state(3, 0, 1, 0, MerchantFeature.SMS_REQUEST)).isEqualTo(FeatureState.AVAILABLE);
		assertThat(state(3, 1, 0, 0, MerchantFeature.SMS_REQUEST)).isEqualTo(FeatureState.UNAVAILABLE);
		assertThat(state(4, 0, 0, 0, MerchantFeature.SMS_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
		assertThat(state(4, 0, 1, 0, MerchantFeature.KAKAO_REQUEST)).isEqualTo(FeatureState.AVAILABLE);
		assertThat(state(4, 1, 0, 0, MerchantFeature.KAKAO_REQUEST)).isEqualTo(FeatureState.UNAVAILABLE);
		assertThat(state(3, 0, 0, 0, MerchantFeature.KAKAO_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
	}

	@Test
	@DisplayName("설정을 [3,4,6] 으로 넓히면 SMS·카카오가 그 유형 모두에서 열린다")
	void widenedConfig() {
		EnumSet<PaymentType> all = EnumSet.of(PaymentType.KEYIN, PaymentType.ONLINE_AUTH, PaymentType.EASY_PAY);
		FeatureRules wide = FeatureRules.of(all, all);
		for (int type : new int[] {3, 4, 6}) {
			assertThat(MerchantFeaturePolicy.stateOf(merchant(type, 0, 0, 0), MerchantFeature.SMS_REQUEST, wide))
					.isEqualTo(FeatureState.AVAILABLE);
			assertThat(MerchantFeaturePolicy.stateOf(merchant(type, 0, 0, 0), MerchantFeature.KAKAO_REQUEST, wide))
					.isEqualTo(FeatureState.AVAILABLE);
		}
	}

	@Test
	@DisplayName("키인은 단말기·키오스크를 뺀 유형(3·4·6)에서 keyin_flg 로 판단, 현금영수증은 간편결제(6)만")
	void keyinAndCashReceipt() {
		for (int type : new int[] {3, 4, 6}) {
			assertThat(state(type, 1, 0, 0, MerchantFeature.KEYIN_REQUEST)).isEqualTo(FeatureState.AVAILABLE);
			assertThat(state(type, 0, 1, 0, MerchantFeature.KEYIN_REQUEST)).isEqualTo(FeatureState.UNAVAILABLE);
		}
		assertThat(state(6, 1, 1, 0, MerchantFeature.CASH_RECEIPT)).isEqualTo(FeatureState.AVAILABLE);
		assertThat(state(3, 0, 0, 0, MerchantFeature.CASH_RECEIPT)).isEqualTo(FeatureState.NOT_APPLICABLE);
		assertThat(state(4, 0, 0, 0, MerchantFeature.CASH_RECEIPT)).isEqualTo(FeatureState.NOT_APPLICABLE);
	}

	@Test
	@DisplayName("거래 취소 요청: 3·4·6 은 플래그와 무관하게 available(정지면 suspended), 1·2·NULL·미정의는 notApplicable")
	void cancelRequest() {
		for (int type : new int[] {3, 4, 6}) {
			for (Integer flag : new Integer[] {0, 1, null}) {
				assertThat(state(type, flag, flag, 0, MerchantFeature.CANCEL_REQUEST)).isEqualTo(FeatureState.AVAILABLE);
			}
			assertThat(state(type, 0, 0, 1, MerchantFeature.CANCEL_REQUEST)).isEqualTo(FeatureState.SUSPENDED);
			assertThat(state(type, 0, 0, null, MerchantFeature.CANCEL_REQUEST)).isEqualTo(FeatureState.SUSPENDED);
		}
		for (Integer type : new Integer[] {1, 2, 5, null}) {
			assertThat(state(type, 0, 0, 0, MerchantFeature.CANCEL_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
			assertThat(state(type, 0, 0, 1, MerchantFeature.CANCEL_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
		}
	}

	@Test
	@DisplayName("정지 가맹점(use_flg ≠ 0·NULL): 결제 유형에 있는 기능은 suspended, 없는 기능은 notApplicable 유지")
	void suspendedMerchant() {
		for (Integer use : new Integer[] {1, 2, null}) {
			assertThat(state(3, 0, 0, use, MerchantFeature.SMS_REQUEST)).isEqualTo(FeatureState.SUSPENDED);
			assertThat(state(3, 0, 0, use, MerchantFeature.KEYIN_REQUEST)).isEqualTo(FeatureState.SUSPENDED);
			assertThat(state(3, 0, 0, use, MerchantFeature.KAKAO_REQUEST)).isEqualTo(FeatureState.NOT_APPLICABLE);
			assertThat(state(6, 0, 0, use, MerchantFeature.CASH_RECEIPT)).isEqualTo(FeatureState.SUSPENDED);
			assertThat(merchant(3, 0, 0, use).status()).isEqualTo(MerchantStatus.SUSPENDED);
		}
		assertThat(merchant(3, 0, 0, 0).status()).isEqualTo(MerchantStatus.ACTIVE);
	}

	@Test
	@DisplayName("결제 유형 NULL·미정의(5)는 모든 기능 notApplicable, 플래그 NULL 은 unavailable")
	void unknownTypeAndNullFlags() {
		for (Integer type : new Integer[] {null, 5}) {
			for (MerchantFeature feature : MerchantFeature.values()) {
				assertThat(MerchantFeaturePolicy.stateOf(merchant(type, 0, 0, 0), feature, RULES)).isEqualTo(FeatureState.NOT_APPLICABLE);
			}
		}
		assertThat(state(3, null, null, 0, MerchantFeature.SMS_REQUEST)).isEqualTo(FeatureState.UNAVAILABLE);
		assertThat(state(3, null, null, 0, MerchantFeature.KEYIN_REQUEST)).isEqualTo(FeatureState.UNAVAILABLE);
	}

	private static FeatureState state(@Nullable Integer type, @Nullable Integer sms, @Nullable Integer keyin, @Nullable Integer use,
			MerchantFeature feature) {
		return MerchantFeaturePolicy.stateOf(merchant(type, sms, keyin, use), feature, RULES);
	}

	private static Merchant merchant(@Nullable Integer type, @Nullable Integer sms, @Nullable Integer keyin, @Nullable Integer use) {
		return Merchant.with()
				.merchantId("M1")
				.merchantName("테스트")
				.paymentType(type)
				.useFlg(use)
				.smsFlg(sms)
				.keyinFlg(keyin)
				.create();
	}
}
