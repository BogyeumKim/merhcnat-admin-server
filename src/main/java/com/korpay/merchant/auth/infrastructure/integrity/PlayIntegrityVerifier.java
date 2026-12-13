package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.stream.StreamSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Android Play Integrity(표준 classic 요청) 검증. 앱은 서버 nonce 를 그대로 requestIntegrityToken 의 nonce 로 넣는다.
 * Google decodeIntegrityToken 응답에서 nonce·패키지·발급 시각, 앱 판정(PLAY_RECOGNIZED + 서명 인증서), 기기 판정(MEETS_DEVICE_INTEGRITY)을 본다.
 * accountDetails(라이선스)는 보지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlayIntegrityVerifier implements DeviceIntegrityVerifier {

	private final PlayIntegrityProperties props;
	private final PlayIntegrityClient client;
	private final Clock clock;

	@Override
	public String platform() {
		return "ANDROID";
	}

	@Override
	public boolean isConfigured() {
		return props.isConfigured();
	}

	@Override
	public IntegrityCheck verify(DeviceInfo device, IntegrityProof proof) {
		String packageName = props.getPackageName();
		if (!isConfigured() || packageName == null) {
			return IntegrityCheck.of(IntegrityVerdict.UNVERIFIED, "NOT_CONFIGURED");
		}
		Optional<JsonNode> payload;
		try {
			payload = client.decode(packageName, proof.getToken());
		} catch (PlayIntegrityClient.PlayIntegrityUnavailableException e) {
			log.warn("Play Integrity 검증 서버 호출 실패", e);
			return IntegrityCheck.of(IntegrityVerdict.ERROR, "VERIFIER_" + e.reason());
		}
		if (payload.isEmpty()) {
			return IntegrityCheck.failed("TOKEN_REJECTED");
		}
		return judge(payload.get(), proof.getNonce(), packageName);
	}

	/** 순서대로 첫 위반을 사유로 쓴다. ex) 루팅 기기 → (FAILED, DEVICE_NOT_TRUSTED) */
	private IntegrityCheck judge(JsonNode payload, String nonce, String packageName) {
		JsonNode request = payload.path("requestDetails");
		JsonNode app = payload.path("appIntegrity");
		if (!nonce.equals(request.path("nonce").asString(""))) {
			return IntegrityCheck.failed("NONCE_MISMATCH");
		}
		if (!packageName.equals(request.path("requestPackageName").asString(""))) {
			return IntegrityCheck.failed("PACKAGE_MISMATCH");
		}
		if (!isFresh(request.path("timestampMillis").asLong(0))) {
			return IntegrityCheck.failed("TOKEN_STALE");
		}
		if (!"PLAY_RECOGNIZED".equals(app.path("appRecognitionVerdict").asString(""))) {
			return IntegrityCheck.failed("APP_NOT_RECOGNIZED");
		}
		if (!packageName.equals(app.path("packageName").asString(""))) {
			return IntegrityCheck.failed("APP_PACKAGE_MISMATCH");
		}
		if (!containsAny(app.path("certificateSha256Digest"), props.allowedDigests())) {
			return IntegrityCheck.failed("CERTIFICATE_MISMATCH");
		}
		if (!containsAny(payload.path("deviceIntegrity").path("deviceRecognitionVerdict"), Set.of("MEETS_DEVICE_INTEGRITY"))) {
			return IntegrityCheck.failed("DEVICE_NOT_TRUSTED");
		}
		return IntegrityCheck.passed();
	}

	private boolean isFresh(long timestampMillis) {
		long ageMillis = Math.abs(clock.millis() - timestampMillis);
		return timestampMillis > 0 && ageMillis <= Duration.ofSeconds(props.getTokenMaxAgeSeconds()).toMillis();
	}

	private static boolean containsAny(JsonNode array, Set<String> allowed) {
		return StreamSupport.stream(array.spliterator(), false).anyMatch(node -> allowed.contains(node.asString("")));
	}
}
