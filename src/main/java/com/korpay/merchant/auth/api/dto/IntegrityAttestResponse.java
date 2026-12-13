package com.korpay.merchant.auth.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** App Attest 키 등록 결과(200). attested=false 는 서버가 검증하지 않는 환경(OFF·설정 없음)이거나 AUDIT 에서 검증 실패 — 앱은 그대로 로그인을 진행한다 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class IntegrityAttestResponse {

	private final boolean attested;

	public static IntegrityAttestResponse from(boolean attested) {
		return new IntegrityAttestResponse(attested);
	}
}
