package com.korpay.merchant.merchant.application;

import com.korpay.merchant.merchant.domain.exception.MerchantErrorCode;
import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.FeatureStateCounts;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantPage;
import com.korpay.merchant.merchant.domain.model.MerchantScope;
import com.korpay.merchant.merchant.domain.model.MerchantSearch;
import com.korpay.merchant.merchant.domain.model.MerchantSummary;
import com.korpay.merchant.merchant.domain.policy.MerchantFeaturePolicy;
import com.korpay.merchant.merchant.domain.repository.MerchantRepository;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.security.UserRole;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 가맹점 조회·기능 상태. 조회는 로그인 사용자의 범위 안에서만, 기능 상태 판단은 {@link MerchantFeaturePolicy}.
 * 범위 밖 가맹점은 없는 가맹점과 같다(존재를 드러내지 않음).
 */
@Service
@RequiredArgsConstructor
public class MerchantService {

	private final MerchantRepository merchants;
	private final MerchantScopeResolver scopes;
	private final MerchantFeatureProperties featureProps;

	/** 가맹점(MID) 계정: 내 가맹점과 기능 상태. 범위 ID 가 없거나 가맹점이 없으면 400 MERCHANT_NOT_FOUND */
	public MerchantView myMerchant(String userId) {
		MerchantScope scope = scopes.scopeOf(userId)
				.filter(s -> s.getRole() == UserRole.MID) // 범위 ID 가 곧 merchant_id 인 계정만
				.orElseThrow(MerchantService::notFound);
		Merchant merchant = merchants.findInScope(scope, scope.getScopeId()).orElseThrow(MerchantService::notFound);
		return view(merchant, featureProps.toRules());
	}

	/** 그룹·대리점 계정: 범위 안 가맹점 합계. 범위가 없으면 모두 0 */
	public MerchantSummary summary(String userId) {
		FeatureRules rules = featureProps.toRules();
		return scopes.scopeOf(userId).map(scope -> merchants.summarize(scope, rules)).orElseGet(MerchantService::emptySummary);
	}

	/** 그룹·대리점 계정: 범위 안 가맹점 목록. 범위가 없으면 빈 목록 */
	public MerchantListResult search(String userId, MerchantSearch search) {
		FeatureRules rules = featureProps.toRules();
		Optional<MerchantScope> scope = scopes.scopeOf(userId);
		MerchantPage page = scope.map(s -> merchants.search(s, search, rules)).orElseGet(() -> MerchantPage.of(List.of(), 0));
		List<MerchantView> items = page.getItems().stream().map(merchant -> view(merchant, rules)).toList();
		return MerchantListResult.with()
				.items(items)
				.page(search.getPage())
				.size(search.getSize())
				.totalCount(page.getTotalCount())
				.create();
	}

	/**
	 * 요청 제출(SMS·카카오·키인 등) 직전 재검증: 범위 안 가맹점이고 그 기능이 available 인가.
	 * 범위 밖·없음 → 400 MERCHANT_NOT_FOUND, 그 밖의 상태 → 400 MERCHANT_FEATURE_UNAVAILABLE.
	 */
	public Merchant requireFeatureAvailable(String userId, String merchantId, MerchantFeature feature) {
		MerchantScope scope = scopes.scopeOf(userId).orElseThrow(MerchantService::notFound);
		Merchant merchant = merchants.findInScope(scope, merchantId).orElseThrow(MerchantService::notFound);
		if (MerchantFeaturePolicy.stateOf(merchant, feature, featureProps.toRules()) != FeatureState.AVAILABLE) {
			throw new BusinessException(MerchantErrorCode.MERCHANT_FEATURE_UNAVAILABLE);
		}
		return merchant;
	}

	private static MerchantView view(Merchant merchant, FeatureRules rules) {
		return MerchantView.of(merchant, merchant.status(), MerchantFeaturePolicy.statesOf(merchant, rules));
	}

	private static MerchantSummary emptySummary() {
		Map<MerchantFeature, FeatureStateCounts> features = new EnumMap<>(MerchantFeature.class);
		for (MerchantFeature feature : MerchantFeature.values()) {
			features.put(feature, FeatureStateCounts.ZERO);
		}
		return MerchantSummary.of(0, 0, features);
	}

	private static BusinessException notFound() {
		return new BusinessException(MerchantErrorCode.MERCHANT_NOT_FOUND);
	}
}
