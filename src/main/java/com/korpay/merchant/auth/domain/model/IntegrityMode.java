package com.korpay.merchant.auth.domain.model;

/** 기기 무결성 검증 적용 단계 (설정 auth.integrity.mode) */
public enum IntegrityMode {

	/** 검증하지 않는다(nonce 도 소진하지 않음) */
	OFF,

	/** 검증 결과를 감사 로그에만 남기고 차단하지 않는다(로컬·개발 서버) */
	AUDIT,

	/**
	 * PASSED 만 통과. ATTESTATION_REQUIRED 는 400 DEVICE_ATTESTATION_REQUIRED, ERROR 는 on-verifier-error 에 따라,
	 * 나머지(FAILED·MISSING·UNVERIFIED)는 400 DEVICE_INSECURE. 플랫폼 검증 설정이 없으면 기동하지 않는다(IntegrityEnforceGuard)
	 */
	ENFORCE
}
