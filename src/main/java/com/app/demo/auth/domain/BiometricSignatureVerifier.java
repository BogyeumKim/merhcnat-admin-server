package com.app.demo.auth.domain;

/** 생체 서명(JWS compact, ES256) 검증. 서명·클레임이 모두 맞을 때만 true */
public interface BiometricSignatureVerifier {

	/**
	 * 확인: 이 키의 서명(alg ES256 만) → 클레임(nonce·aud·azp·purpose·dih) = 기대값 → iat 허용 오차(exp 는 있으면).
	 * 헤더 kid 는 키를 고르는 데 쓰지 않고, 있으면 이 키 ID 와 같아야 한다.
	 */
	boolean verifies(BiometricKey key, String jws, BiometricSigningClaims expected);
}
