package com.korpay.merchant.auth.domain.model;

/** 기기 무결성(루팅·탈옥·변조 앱) 검증 결과 */
public enum IntegrityVerdict {

	/** 정품 앱 + 무결한 기기로 확인됨 */
	PASSED,

	/** 토큰이 틀렸거나 nonce 가 없음·재사용·다른 기기 것이거나, 앱·기기가 무결하지 않음 */
	FAILED,

	/** 요청에 무결성 정보가 없음(구버전 앱 포함) */
	MISSING,

	/** iOS: 이 키 ID 가 등록(attestation)되지 않았다. 앱은 키를 등록한 뒤 다시 로그인한다 */
	ATTESTATION_REQUIRED,

	/** 검증 서버(Google Play Integrity API) 호출이 실패해 판단하지 못함(일시 장애·할당량 초과·인증 오류) */
	ERROR,

	/** 이 플랫폼의 검증 설정이 없어 판단하지 않음(로컬·개발 서버). ENFORCE 는 설정이 없으면 기동하지 않는다 */
	UNVERIFIED
}
