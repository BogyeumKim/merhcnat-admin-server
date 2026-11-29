package com.app.demo.auth.domain;

/**
 * 플랫폼 무결성 토큰 검증 포트. 구현은 Android Play Integrity, iOS App Attest 로 나뉜다.
 * nonce 의 발급·소진·기기 일치는 호출자가 이미 확인했고, 구현은 토큰 안의 nonce 가 같은지와 기기·앱 판정만 본다.
 */
public interface DeviceIntegrityVerifier {

	/** platform(IOS | ANDROID) 의 무결성 토큰을 검증한다. */
	IntegrityVerdict verify(String platform, IntegrityProof proof);
}
