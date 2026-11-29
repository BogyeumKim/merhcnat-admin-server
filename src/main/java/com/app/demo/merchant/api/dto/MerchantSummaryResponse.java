package com.app.demo.merchant.api.dto;

import com.app.demo.global.config.SupportProperties;
import com.app.demo.merchant.domain.MerchantSummary;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 그룹·대리점 계정의 가맹점 합계.
 * totalCount = 범위 안 전체 가맹점, activeCount = 이용 중, features.{기능}.{available|unavailable|suspended|notApplicable} = 그 상태인 가맹점 수
 * (기능마다 네 값의 합 = totalCount). 서버는 숫자만 주고, 메뉴 표시(활성·흐림·숨김·정지 문구)는 클라이언트가 이 숫자로 정한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantSummaryResponse {

	private final long totalCount;

	private final long activeCount;

	private final FeatureCountsResponse features;

	/** 고객 지원 안내(카카오톡 상담 주소) */
	private final SupportResponse support;

	public static MerchantSummaryResponse from(MerchantSummary summary, SupportProperties support) {
		return MerchantSummaryResponse.with()
				.totalCount(summary.totalCount())
				.activeCount(summary.activeCount())
				.features(FeatureCountsResponse.from(summary.features()))
				.support(SupportResponse.from(support))
				.create();
	}
}
