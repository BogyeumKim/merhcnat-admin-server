package com.korpay.merchant.auth.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 앱이 JWS(ES256) 클레임에 그대로 넣어 서명할 값(앱은 iat 필수·exp 선택만 더한다).
 * 검증 때는 저장한 챌린지로 다시 만들어 비교한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricSigningClaims {

	/** 서버 챌린지 값(일회용, RFC 9449 DPoP 의 서버 nonce 방식). 챌린지 ID 와 같다 */
	private final String nonce;

	/** 이 서버(설정 auth.biometric.audience) */
	private final String aud;

	/** 이 앱(설정 auth.biometric.authorized-party) */
	private final String azp;

	/** 용도(ENROLL / LOGIN) */
	private final String purpose;

	/** 챌린지를 받은 기기 ID 의 SHA-256 hex */
	private final String dih;
}
