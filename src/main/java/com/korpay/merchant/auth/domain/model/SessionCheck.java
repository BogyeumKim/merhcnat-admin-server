package com.korpay.merchant.auth.domain.model;

/** 요청 토큰과 저장된 세션을 비교한 결과 */
public enum SessionCheck {
	/** 현재 세션의 토큰(무활동 만료를 연장했다) */
	CURRENT,
	/** 세션 없음(무활동·토큰 만료, 잠금 등) */
	MISSING,
	/** 다른 로그인으로 교체됨(연장하지 않았다) */
	REPLACED
}
