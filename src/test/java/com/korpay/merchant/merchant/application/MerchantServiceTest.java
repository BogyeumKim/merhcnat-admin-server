package com.korpay.merchant.merchant.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.korpay.merchant.merchant.domain.exception.MerchantErrorCode;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantScope;
import com.korpay.merchant.merchant.domain.repository.MerchantRepository;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.security.UserRole;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 요청 제출 직전 검증(requireFeatureAvailable)과 MID 계정의 내 가맹점 조회 */
class MerchantServiceTest {

	private static final String USER = "u1";
	private static final MerchantScope L1_SCOPE = MerchantScope.of(UserRole.L1_VID, "V1");

	private final MerchantRepository merchants = mock(MerchantRepository.class);
	private final MerchantScopeResolver scopes = mock(MerchantScopeResolver.class);
	private final MerchantService service = new MerchantService(merchants, scopes, new MerchantFeatureProperties(Set.of(3), Set.of(4)));

	@Test
	@DisplayName("범위 안 + 기능 available 이면 가맹점을 돌려준다")
	void availablePasses() {
		Merchant merchant = merchant(3, 0);
		when(scopes.scopeOf(USER)).thenReturn(Optional.of(L1_SCOPE));
		when(merchants.findInScope(L1_SCOPE, "M1")).thenReturn(Optional.of(merchant));

		assertThat(service.requireFeatureAvailable(USER, "M1", MerchantFeature.SMS_REQUEST)).isEqualTo(merchant);
	}

	@Test
	@DisplayName("범위 밖(또는 없는) 가맹점은 존재를 드러내지 않고 400 MERCHANT_NOT_FOUND")
	void outOfScopeIsNotFound() {
		when(scopes.scopeOf(USER)).thenReturn(Optional.of(L1_SCOPE));
		when(merchants.findInScope(any(), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.requireFeatureAvailable(USER, "M9", MerchantFeature.SMS_REQUEST))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(MerchantErrorCode.MERCHANT_NOT_FOUND));
	}

	@Test
	@DisplayName("범위가 없는 사용자는 저장소를 부르지 않고 400 MERCHANT_NOT_FOUND")
	void noScopeIsNotFound() {
		when(scopes.scopeOf(USER)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.requireFeatureAvailable(USER, "M1", MerchantFeature.SMS_REQUEST))
				.isInstanceOf(BusinessException.class);
		verifyNoInteractions(merchants);
	}

	@Test
	@DisplayName("기능이 available 이 아니면(미사용·정지·해당 없음) 400 MERCHANT_FEATURE_UNAVAILABLE")
	void unavailableRejected() {
		when(scopes.scopeOf(USER)).thenReturn(Optional.of(L1_SCOPE));
		when(merchants.findInScope(L1_SCOPE, "M1")).thenReturn(Optional.of(merchant(3, 1)));
		when(merchants.findInScope(L1_SCOPE, "M2")).thenReturn(Optional.of(merchant(1, 0)));

		for (String id : new String[] {"M1", "M2"}) {
			assertThatThrownBy(() -> service.requireFeatureAvailable(USER, id, MerchantFeature.SMS_REQUEST))
					.isInstanceOfSatisfying(BusinessException.class,
							e -> assertThat(e.getErrorCode()).isEqualTo(MerchantErrorCode.MERCHANT_FEATURE_UNAVAILABLE));
		}
	}

	@Test
	@DisplayName("내 가맹점은 MID 범위일 때만 조회한다(다른 역할 범위면 400 MERCHANT_NOT_FOUND)")
	void myMerchantRequiresMidScope() {
		when(scopes.scopeOf(USER)).thenReturn(Optional.of(L1_SCOPE));

		assertThatThrownBy(() -> service.myMerchant(USER)).isInstanceOf(BusinessException.class);
		verifyNoInteractions(merchants);
	}

	private static Merchant merchant(int type, int sms) {
		return Merchant.with()
				.merchantId("M1")
				.merchantName("테스트")
				.l1Vid("V1")
				.paymentType(type)
				.useFlg(0)
				.smsFlg(sms)
				.keyinFlg(0)
				.create();
	}
}
