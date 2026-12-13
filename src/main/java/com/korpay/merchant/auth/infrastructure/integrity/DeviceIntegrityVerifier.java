package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.user.domain.model.DeviceInfo;

/**
 * 플랫폼별 기기 무결성 토큰 검증(구현: Android {@link PlayIntegrityVerifier} / iOS {@link AppAttestVerifier}).
 * nonce 소진·기기 일치는 호출자가 이미 확인했다. 구현은 토큰 안 nonce 일치와 앱·기기 판정만 본다. 설정이 없으면 UNVERIFIED.
 */
public interface DeviceIntegrityVerifier {

	/** 이 구현이 맡는 플랫폼(DeviceInfo.platform 과 같은 IOS | ANDROID) */
	String platform();

	/** 설정(패키지·Team ID 등)이 있어 실제로 검증하는가. ENFORCE 기동 가드가 확인한다 */
	boolean isConfigured();

	IntegrityCheck verify(DeviceInfo device, IntegrityProof proof);
}
