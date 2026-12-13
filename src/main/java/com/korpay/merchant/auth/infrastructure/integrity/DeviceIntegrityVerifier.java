package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;

/**
 * 기기 무결성 토큰 검증(구현: Android Play Integrity / iOS App Attest).
 * nonce 소진·기기 일치는 호출자가 이미 확인했다. 구현은 토큰 안 nonce 일치와 기기·앱 판정만 본다.
 */
public interface DeviceIntegrityVerifier {

	/** platform(IOS | ANDROID) 의 무결성 토큰을 검증한다. */
	IntegrityVerdict verify(String platform, IntegrityProof proof);
}
