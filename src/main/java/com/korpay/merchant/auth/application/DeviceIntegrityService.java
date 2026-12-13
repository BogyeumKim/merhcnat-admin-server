package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.redis.IntegrityNonceStore;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.auth.domain.policy.IntegrityPolicy;
import com.korpay.merchant.auth.infrastructure.integrity.DeviceIntegrityVerifier;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.RandomTokens;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 기기 무결성(루팅·탈옥·변조 앱) 검증.
 * 앱은 로그인 직전에 nonce 를 받아 플랫폼 무결성 토큰에 넣고, 로그인 요청 device.integrity 로 보낸다.
 * 결과는 감사 로그에 남기고, 차단 여부는 설정 모드(OFF / AUDIT / ENFORCE)로 정한다.
 * <p>
 * TODO: 실제 검증기(Play Integrity / App Attest)를 붙인 뒤 모드를 AUDIT(기록만) → ENFORCE(차단)로 바꾼다.
 *       AUDIT 는 변조 앱·루팅/탈옥 기기를 기록만 하고 막지 못한다. 생체 서명 등을 실시간 악용하는 것을 막는 것은 ENFORCE 다.
 */
@Service
@RequiredArgsConstructor
public class DeviceIntegrityService {

	private final IntegrityNonceStore nonces;
	private final DeviceIntegrityVerifier verifier;
	private final IntegrityProperties props;

	/** 이 기기에서만 한 번 쓸 수 있는 nonce 를 발급한다. */
	public IntegrityNonce issueNonce(String deviceId) {
		String nonce = RandomTokens.newToken();
		long ttlSeconds = props.getNonceTtlSeconds();
		nonces.save(nonce, Sha256.hex(deviceId), Duration.ofSeconds(ttlSeconds));
		return IntegrityNonce.of(nonce, ttlSeconds);
	}

	/** 로그인 맨 앞에서 호출한다. ENFORCE 이고 FAILED·MISSING 이면 400 DEVICE_INSECURE. */
	public void check(DeviceInfo device, @Nullable IntegrityProof proof) {
		IntegrityMode mode = props.getMode();
		if (mode == IntegrityMode.OFF) {
			return;
		}
		IntegrityVerdict verdict = verdictOf(device, proof);
		AuthAuditContext.integrity(verdict.name());
		Optional<ErrorCode> rejection = IntegrityPolicy.check(mode, verdict);
		if (rejection.isPresent()) {
			throw new BusinessException(rejection.orElseThrow());
		}
	}

	/** 정보 없음 → MISSING, nonce 가 없음·재사용·다른 기기 것 → FAILED, 그 외는 플랫폼 검증 결과 */
	private IntegrityVerdict verdictOf(DeviceInfo device, @Nullable IntegrityProof proof) {
		if (proof == null) {
			return IntegrityVerdict.MISSING;
		}
		String requestDeviceIdHash = Sha256.hex(device.getDeviceId());
		boolean nonceValid = nonces.consume(proof.getNonce()).filter(requestDeviceIdHash::equals).isPresent();
		if (!nonceValid) {
			return IntegrityVerdict.FAILED;
		}
		return verifier.verify(device.getPlatform(), proof);
	}
}
