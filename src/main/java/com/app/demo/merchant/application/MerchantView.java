package com.app.demo.merchant.application;

import com.app.demo.merchant.domain.model.FeatureState;
import com.app.demo.merchant.domain.model.Merchant;
import com.app.demo.merchant.domain.model.MerchantFeature;
import com.app.demo.merchant.domain.model.MerchantStatus;
import java.util.Map;

/** 가맹점 + 서버가 판단한 상태·기능 상태(응답 변환용) */
public record MerchantView(Merchant merchant, MerchantStatus status, Map<MerchantFeature, FeatureState> features) {
}
