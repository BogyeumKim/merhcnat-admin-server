package com.korpay.merchant.home.infrastructure;

import com.korpay.merchant.home.domain.model.HomeSummary;

/** 홈 요약 값 조회. 지금은 가짜 구현(DummyHomeSummaryProvider)뿐이고, 실제 거래·정산 집계 구현으로 교체한다. */
public interface HomeSummaryProvider {

	HomeSummary summaryOf(String userId);
}
