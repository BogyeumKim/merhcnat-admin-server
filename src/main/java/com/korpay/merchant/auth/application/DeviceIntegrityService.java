package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.auth.domain.policy.IntegrityPolicy;
import com.korpay.merchant.auth.infrastructure.integrity.AppAttestVerifier;
import com.korpay.merchant.auth.infrastructure.integrity.DeviceIntegrityVerifier;
import com.korpay.merchant.auth.infrastructure.redis.IntegrityNonceStore;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.RandomTokens;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 기기 무결성(루팅·탈옥·변조 앱) 검증.
 * 앱은 로그인 직전에 nonce 를 받아 플랫폼 무결성 토큰(Android Play Integrity / iOS App Attest assertion)에 넣고, 로그인 요청 device.integrity 로 보낸다.
 * iOS 는 키마다 한 번 {@link #attest} 로 App Attest 키를 등록해 둔다.
 * 결과는 감사 로그(integrity·integrityReason)에 남기고, 차단 여부는 설정 모드(OFF / AUDIT / ENFORCE)로 정한다.
 */
@Service
@RequiredArgsConstructor
public class DeviceIntegrityService {

	private final IntegrityNonceStore nonces;
	private final List<DeviceIntegrityVerifier> verifiers;
	private final AppAttestVerifier appAttest;
	private final IntegrityProperties props;

	/** 이 기기에서만 한 번 쓸 수 있는 nonce 를 발급한다. */
	public IntegrityNonce issueNonce(String deviceId) {
		String nonce = RandomTokens.newToken();
		long ttlSeconds = props.getNonceTtlSeconds();
		nonces.save(nonce, Sha256.hex(deviceId), Duration.ofSeconds(ttlSeconds));
		return IntegrityNonce.of(nonce, ttlSeconds);
	}

	/** 로그인 맨 앞에서 호출한다. ENFORCE 에서 PASSED 가 아니면 IntegrityPolicy 의 오류로 막는다. */
	public void check(DeviceInfo device, @Nullable IntegrityProof proof) {
		IntegrityMode mode = props.getMode();
		if (mode == IntegrityMode.OFF) {
			return;
		}
		IntegrityCheck result = checkOf(device, proof);
		enforce(mode, result);
	}

	/**
	 * iOS App Attest 키 등록. OFF 면 검증 없이 false. 검증되면 true, 아니면 ENFORCE 는 400 DEVICE_INSECURE·AUDIT 는 false.
	 * nonce 는 로그인과 같은 발급 API 의 것을 이 기기로 한 번 쓴다.
	 */
	public boolean attest(IntegrityAttestCommand command) {
		IntegrityMode mode = props.getMode();
		if (mode == IntegrityMode.OFF) {
			return false;
		}
		String deviceIdHash = Sha256.hex(command.getDeviceId());
		IntegrityCheck result = consumeNonce(command.getNonce(), deviceIdHash)
				? appAttest.attest(deviceIdHash, command.getKeyId(), command.getNonce(), command.getAttestation())
				: IntegrityCheck.failed("NONCE_INVALID");
		enforce(mode, result);
		return result.getVerdict() == IntegrityVerdict.PASSED;
	}

	private void enforce(IntegrityMode mode, IntegrityCheck result) {
		AuthAuditContext.integrity(result.getVerdict().name(), result.getReason());
		Optional<ErrorCode> rejection = IntegrityPolicy.check(mode, result.getVerdict(), props.getOnVerifierError());
		if (rejection.isPresent()) {
			throw new BusinessException(rejection.orElseThrow());
		}
	}

	/** 정보 없음 → MISSING, nonce 가 없음·재사용·다른 기기 것 → FAILED, 그 외는 플랫폼 검증 결과 */
	private IntegrityCheck checkOf(DeviceInfo device, @Nullable IntegrityProof proof) {
		if (proof == null) {
			return IntegrityCheck.of(IntegrityVerdict.MISSING, "NO_PROOF");
		}
		if (!consumeNonce(proof.getNonce(), Sha256.hex(device.getDeviceId()))) {
			return IntegrityCheck.failed("NONCE_INVALID");
		}
		return verifiers.stream()
				.filter(verifier -> verifier.platform().equals(device.getPlatform()))
				.findFirst()
				.map(verifier -> verifier.verify(device, proof))
				.orElseGet(() -> IntegrityCheck.of(IntegrityVerdict.UNVERIFIED, "NO_VERIFIER"));
	}

	private boolean consumeNonce(String nonce, String deviceIdHash) {
		return nonces.consume(nonce).filter(deviceIdHash::equals).isPresent();
	}
}
