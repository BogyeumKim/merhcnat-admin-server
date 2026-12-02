package com.app.demo.auth.domain;

/**
 * 앱이 JWS(ES256) 클레임에 그대로 넣어 서명할 값. 서버가 챌린지 응답으로 내려주고, 검증 때는 Redis 에 저장한 챌린지로 다시 만들어 비교한다.
 * (앱은 여기에 iat(필수)·exp(선택)만 더한다)
 *
 * @param nonce   서버 챌린지 값(일회용, RFC 9449 DPoP 의 서버 nonce 방식). 챌린지 ID 와 같다
 * @param aud     이 서버(설정 auth.biometric.audience)
 * @param azp     이 앱(설정 auth.biometric.authorized-party)
 * @param purpose 용도(ENROLL / LOGIN)
 * @param dih     챌린지를 받은 기기 ID 의 SHA-256 hex
 */
public record BiometricSigningClaims(String nonce, String aud, String azp, String purpose, String dih) {
}
