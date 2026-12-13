package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.stream.StreamSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Android Play Integrity standard 요청 검증(Google 권장 기본 방식). 앱은 서버 nonce 로 만든
 * requestHash = base64url(SHA-256(nonce UTF-8)), 패딩 없음 43자 를 requestIntegrityCheck(StandardIntegrityTokenRequest)의 requestHash 로 넣는다
 * (Google 문서: requestHash 는 요청 값의 digest, 최대 500바이트, 평문 민감 정보 금지).
 * Google decodeIntegrityToken 응답에서 requestHash·패키지·발급 시각, 앱 판정(PLAY_RECOGNIZED + 서명 인증서), 기기 판정(MEETS_DEVICE_INTEGRITY)을 본다.
 * 같은 토큰의 재사용은 Google 이 판정을 비워 막고(standard 재전송 방지), 서버 nonce 는 일회용이라 같은 requestHash 를 다시 쓸 수 없다.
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
		if (!constantTimeEquals(requestHash(nonce), request.path("requestHash").asString(""))) {
			return IntegrityCheck.failed("REQUEST_HASH_MISMATCH");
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

	/** 앱과 같은 규칙: base64url(SHA-256(nonce UTF-8)), 패딩 없음 ex) 43자 */
	static String requestHash(String nonce) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 을 쓸 수 없습니다", e);
		}
	}

	private static boolean constantTimeEquals(String expected, String actual) {
		return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
	}

	private boolean isFresh(long timestampMillis) {
		long ageMillis = Math.abs(clock.millis() - timestampMillis);
		return timestampMillis > 0 && ageMillis <= Duration.ofSeconds(props.getTokenMaxAgeSeconds()).toMillis();
	}

	private static boolean containsAny(JsonNode array, Set<String> allowed) {
		return StreamSupport.stream(array.spliterator(), false).anyMatch(node -> allowed.contains(node.asString("")));
	}
}
