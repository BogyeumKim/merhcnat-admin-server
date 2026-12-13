package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.infrastructure.integrity.DeviceIntegrityVerifier;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * auth.integrity.mode = ENFORCE 인데 플랫폼 검증 설정(Android 패키지·인증서 지문, iOS Team ID·bundle ID)이 없으면 기동을 막는다.
 * 설정이 빠진 채 켜지면 그 플랫폼 로그인이 전부 400 DEVICE_INSECURE(UNVERIFIED) 가 되기 때문이다.
 */
@Component
class IntegrityEnforceGuard {

	IntegrityEnforceGuard(IntegrityProperties props, List<DeviceIntegrityVerifier> verifiers) {
		if (props.getMode() != IntegrityMode.ENFORCE) {
			return;
		}
		List<String> missing = verifiers.stream().filter(verifier -> !verifier.isConfigured()).map(DeviceIntegrityVerifier::platform).toList();
		if (!missing.isEmpty()) {
			throw new IllegalStateException("auth.integrity.mode=ENFORCE 에는 플랫폼 검증 설정이 필요합니다(auth.integrity.android·ios): " + missing);
		}
	}
}
