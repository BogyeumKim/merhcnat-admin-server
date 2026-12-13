package com.korpay.merchant.auth.domain.model;

/** 기기 무결성 검증 적용 단계 (설정 auth.integrity.mode) */
public enum IntegrityMode {

	/** 검증하지 않는다(nonce 도 소진하지 않음) */
	OFF,

	/** 검증 결과를 감사 로그에만 남기고 차단하지 않는다 */
	AUDIT,

	/** FAILED·MISSING 이면 400 DEVICE_INSECURE 로 막는다. UNVERIFIED 는 통과한다 */
	ENFORCE
}
