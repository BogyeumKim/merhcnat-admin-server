package com.app.demo.merchant.application;

import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.security.UserRole;
import com.app.demo.merchant.config.MerchantFeatureProperties;
import com.app.demo.merchant.domain.FeatureRules;
import com.app.demo.merchant.domain.FeatureState;
import com.app.demo.merchant.domain.FeatureStateCounts;
import com.app.demo.merchant.domain.Merchant;
import com.app.demo.merchant.domain.MerchantFeature;
import com.app.demo.merchant.domain.MerchantPage;
import com.app.demo.merchant.domain.MerchantRepository;
import com.app.demo.merchant.domain.MerchantScope;
import com.app.demo.merchant.domain.MerchantSearch;
import com.app.demo.merchant.domain.MerchantSummary;
import com.app.demo.merchant.domain.policy.MerchantFeaturePolicy;
import com.app.demo.merchant.exception.MerchantErrorCode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 가맹점 조회와 기능 상태. 모든 조회는 로그인 사용자의 범위 안에서만 하고, 기능 상태는 {@link MerchantFeaturePolicy} 가 판단한다.
 * 범위 밖 가맹점은 없는 가맹점과 똑같이 다룬다(존재 여부를 드러내지 않는다).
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
				.filter(s -> s.role() == UserRole.MID) // 범위 ID 가 곧 merchant_id 인 계정만
				.orElseThrow(MerchantService::notFound);
		Merchant merchant = merchants.findInScope(scope, scope.scopeId()).orElseThrow(MerchantService::notFound);
		return view(merchant);
	}

	/**
	 * 가맹점 상세(모든 업무 역할). 범위 안의 가맹점만 보인다 — MID 계정은 자기 가맹점만, 그룹·대리점은 범위 안 가맹점.
	 * 범위 밖·없는 가맹점은 400 MERCHANT_NOT_FOUND(구분하지 않음).
	 */
	public MerchantView detail(String userId, String merchantId) {
		MerchantScope scope = scopes.scopeOf(userId).orElseThrow(MerchantService::notFound);
		Merchant merchant = merchants.findInScope(scope, merchantId).orElseThrow(MerchantService::notFound);
		return view(merchant);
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
		MerchantPage page = scope.map(s -> merchants.search(s, search, rules)).orElseGet(() -> new MerchantPage(List.of(), 0));
		List<MerchantView> items = page.items().stream().map(merchant -> view(merchant, rules)).toList();
		return new MerchantListResult(items, search.page(), search.size(), page.totalCount());
	}

	/**
	 * 요청 제출(SMS·카카오·키인 등) 직전 검증: 이 사용자 범위 안의 가맹점이고 그 기능이 지금 available 인가.
	 * 범위 밖·없는 가맹점은 400 MERCHANT_NOT_FOUND(구분하지 않음), 그 밖의 상태는 400 MERCHANT_FEATURE_UNAVAILABLE.
	 */
	public Merchant requireFeatureAvailable(String userId, String merchantId, MerchantFeature feature) {
		MerchantScope scope = scopes.scopeOf(userId).orElseThrow(MerchantService::notFound);
		Merchant merchant = merchants.findInScope(scope, merchantId).orElseThrow(MerchantService::notFound);
		if (MerchantFeaturePolicy.stateOf(merchant, feature, featureProps.toRules()) != FeatureState.AVAILABLE) {
			throw new BusinessException(MerchantErrorCode.MERCHANT_FEATURE_UNAVAILABLE);
		}
		return merchant;
	}

	private MerchantView view(Merchant merchant) {
		return view(merchant, featureProps.toRules());
	}

	private static MerchantView view(Merchant merchant, FeatureRules rules) {
		return new MerchantView(merchant, merchant.status(), MerchantFeaturePolicy.statesOf(merchant, rules));
	}

	private static MerchantSummary emptySummary() {
		Map<MerchantFeature, FeatureStateCounts> features = new EnumMap<>(MerchantFeature.class);
		for (MerchantFeature feature : MerchantFeature.values()) {
			features.put(feature, FeatureStateCounts.ZERO);
		}
		return new MerchantSummary(0, 0, features);
	}

	private static BusinessException notFound() {
		return new BusinessException(MerchantErrorCode.MERCHANT_NOT_FOUND);
	}
}
