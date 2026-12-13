package com.korpay.merchant.merchant.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 가맹점 기능 상태. key 는 API 값이다. 앱·웹은 이 값만 보고 그린다(플래그를 조합하지 않는다).
 * <ul>
 *   <li>available: 사용 가능</li>
 *   <li>unavailable: 이 결제 유형에는 있는 기능이지만 미사용·정지(플래그 ≠ 0) → 흐리게 + 영업담당자 안내</li>
 *   <li>suspended: 가맹점 자체가 정지 → 흐리게 + 영업담당자 안내</li>
 *   <li>notApplicable: 이 결제 유형에는 없는 기능 → 메뉴와 내역을 숨긴다</li>
 * </ul>
 */
@Getter
@RequiredArgsConstructor
public enum FeatureState {
	AVAILABLE("available"),
	UNAVAILABLE("unavailable"),
	SUSPENDED("suspended"),
	NOT_APPLICABLE("notApplicable");

	private final String key;

	public static Optional<FeatureState> fromKey(String key) {
		return Arrays.stream(values()).filter(state -> state.key.equals(key)).findFirst();
	}
}
