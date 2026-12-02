package com.app.demo.auth.domain;

/** 생체 서명(JWS compact, ES256) 검증 포트. 서명과 클레임이 모두 맞을 때만 true, 형식이 깨졌거나 하나라도 다르면 false */
public interface BiometricSignatureVerifier {

	/**
	 * 이 공개키로 서명했고(alg = ES256 만), 클레임이 기대값과 같은지(nonce·aud·azp·purpose·dih),
	 * iat 가 허용 오차 안인지(exp 는 있으면 확인) 본다. 헤더 kid 는 고르는 데 쓰지 않고, 있으면 이 키의 ID 와 같아야 한다.
	 */
	boolean verifies(BiometricKey key, String jws, BiometricSigningClaims expected);
}
