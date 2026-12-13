package com.korpay.merchant.merchant.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * 한 기능에 대해 상태별 가맹점 수. 네 값의 합 = 범위 안 전체 가맹점 수(상태는 서로 겹치지 않고 빠짐없이 나뉜다).
 * 화면을 어떻게 그릴지(활성·흐림·숨김·정지 문구)는 클라이언트가 이 숫자로 정한다.
 */
@Getter
@EqualsAndHashCode
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeatureStateCounts {

	public static final FeatureStateCounts ZERO = new FeatureStateCounts(0, 0, 0, 0);

	private final long available;

	private final long unavailable;

	private final long suspended;

	private final long notApplicable;

	public long total() {
		return available + unavailable + suspended + notApplicable;
	}
}
