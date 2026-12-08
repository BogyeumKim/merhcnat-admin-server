package com.app.demo.merchant.domain.model;

/**
 * 한 기능에 대해 상태별 가맹점 수. 네 값의 합 = 범위 안 전체 가맹점 수(상태는 서로 겹치지 않고 빠짐없이 나뉜다).
 * 화면을 어떻게 그릴지(활성·흐림·숨김·정지 문구)는 클라이언트가 이 숫자로 정한다.
 */
public record FeatureStateCounts(long available, long unavailable, long suspended, long notApplicable) {

	public static final FeatureStateCounts ZERO = new FeatureStateCounts(0, 0, 0, 0);

	public long total() {
		return available + unavailable + suspended + notApplicable;
	}
}
