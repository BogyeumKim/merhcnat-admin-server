package com.korpay.merchant.merchant.domain.repository;

import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantPage;
import com.korpay.merchant.merchant.domain.model.MerchantScope;
import com.korpay.merchant.merchant.domain.model.MerchantSearch;
import com.korpay.merchant.merchant.domain.model.MerchantSummary;
import java.util.Optional;

/** 가맹점 저장소. 모든 조회에 범위 조건을 붙인다(범위 밖 가맹점은 없는 것과 같다). */
public interface MerchantRepository {

	/** 범위 안의 가맹점 하나. 범위 밖이거나 없으면 empty(둘을 구분하지 않는다) */
	Optional<Merchant> findInScope(MerchantScope scope, String merchantId);

	/** 범위 안 가맹점의 상태·기능별 수(조회 한 번) */
	MerchantSummary summarize(MerchantScope scope, FeatureRules rules);

	/** 범위 안 가맹점 목록(merchant_id 순) */
	MerchantPage search(MerchantScope scope, MerchantSearch search, FeatureRules rules);
}
