package com.korpay.merchant.auth.domain.model;

/** 기기 무결성(루팅·탈옥·변조 앱) 검증 결과 */
public enum IntegrityVerdict {

	/** 정품 앱 + 무결한 기기로 확인됨 */
	PASSED,

	/** 토큰이 틀렸거나 nonce 가 없음·재사용·다른 기기 것이거나, 기기가 무결하지 않음 */
	FAILED,

	/** 요청에 무결성 정보가 없음 */
	MISSING,

	/** 실제 검증기(Play Integrity / App Attest)가 아직 붙지 않아 판단하지 않음 */
	UNVERIFIED
}
