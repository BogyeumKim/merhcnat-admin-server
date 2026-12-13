package com.korpay.merchant.merchant.application;

import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantStatus;
import java.util.Map;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 가맹점 + 서버가 판단한 상태·기능 상태(응답 변환용) */
@Getter
@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
public class MerchantView {

	private final Merchant merchant;

	private final MerchantStatus status;

	private final Map<MerchantFeature, FeatureState> features;
}
