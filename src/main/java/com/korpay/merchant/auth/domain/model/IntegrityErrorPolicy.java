package com.korpay.merchant.auth.domain.model;

/** ENFORCE 에서 검증 서버 장애(IntegrityVerdict.ERROR)를 어떻게 다룰지 (설정 auth.integrity.on-verifier-error) */
public enum IntegrityErrorPolicy {

	/** 통과시키고 감사 로그에 integrity=ERROR 로 남긴다(기본: 외부 장애·할당량 초과로 전체 로그인이 막히지 않게) */
	ALLOW,

	/** 503 INTEGRITY_CHECK_UNAVAILABLE 로 막는다 */
	BLOCK
}
