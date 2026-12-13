package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Google decodeIntegrityToken 응답(가짜 클라이언트)으로 판정 규칙을 확인한다 */
class PlayIntegrityVerifierTest {

	private static final String PACKAGE = "com.example.merchant";
	private static final byte[] CERT = HexFormat.of().parseHex("aa".repeat(32));
	private static final String CERT_COLON_HEX = "AA:".repeat(31) + "AA";
	private static final Instant NOW = Instant.parse("2026-12-13T03:00:00Z");
	private static final DeviceInfo DEVICE = DeviceInfo.of("device-a", "ANDROID", null, null, null);
	private static final String NONCE = "server-nonce-1234567890";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final PlayIntegrityClient client = mock(PlayIntegrityClient.class);
	private final PlayIntegrityVerifier verifier = new PlayIntegrityVerifier(
			new PlayIntegrityProperties(PACKAGE, List.of(CERT_COLON_HEX), 300, 5), client, Clock.fixed(NOW, ZoneOffset.UTC));

	@Test
	@DisplayName("정상 standard 토큰(requestHash·패키지·시각·PLAY_RECOGNIZED·인증서·MEETS_DEVICE_INTEGRITY)은 PASSED")
	void passes() {
		assertThat(verifyWith(UnaryOperator.identity()).getVerdict()).isEqualTo(IntegrityVerdict.PASSED);
	}

	@Test
	@DisplayName("항목마다 다르면 FAILED 이고 사유를 남긴다")
	void failsWithReason() {
		assertFailed(p -> set(p, "requestDetails", "requestHash", "other"), "REQUEST_HASH_MISMATCH");
		assertFailed(p -> set(p, "requestDetails", "requestHash", NONCE), "REQUEST_HASH_MISMATCH");   // nonce 원문(해시 안 함)은 거절
		assertFailed(p -> { ((ObjectNode) p.get("requestDetails")).remove("requestHash"); return p; }, "REQUEST_HASH_MISMATCH");
		assertFailed(p -> set(p, "requestDetails", "requestPackageName", "com.evil"), "PACKAGE_MISMATCH");
		assertFailed(p -> setLong(p, NOW.minusSeconds(301).toEpochMilli()), "TOKEN_STALE");
		assertFailed(p -> set(p, "appIntegrity", "appRecognitionVerdict", "UNRECOGNIZED_VERSION"), "APP_NOT_RECOGNIZED");
		assertFailed(p -> set(p, "appIntegrity", "packageName", "com.evil"), "APP_PACKAGE_MISMATCH");
		assertFailed(p -> array(p, "appIntegrity", "certificateSha256Digest", b64(HexFormat.of().parseHex("bb".repeat(32)))), "CERTIFICATE_MISMATCH");
		assertFailed(p -> deviceVerdicts(p), "DEVICE_NOT_TRUSTED");
		assertFailed(p -> deviceVerdicts(p, "MEETS_BASIC_INTEGRITY"), "DEVICE_NOT_TRUSTED");
	}

	@Test
	@DisplayName("Google 이 토큰을 거절(400)하면 FAILED, 호출 장애는 ERROR(기기 판정 아님)")
	void googleOutcomes() {
		given(client.decode(anyString(), anyString())).willReturn(Optional.empty());
		assertThat(verifier.verify(DEVICE, proof()).getReason()).isEqualTo("TOKEN_REJECTED");

		given(client.decode(anyString(), anyString())).willThrow(new PlayIntegrityClient.PlayIntegrityUnavailableException("HTTP_503"));
		IntegrityCheck error = verifier.verify(DEVICE, proof());
		assertThat(error.getVerdict()).isEqualTo(IntegrityVerdict.ERROR);
		assertThat(error.getReason()).isEqualTo("VERIFIER_HTTP_503");
	}

	@Test
	@DisplayName("패키지·인증서 설정이 없으면 Google 을 부르지 않고 UNVERIFIED")
	void unconfigured() {
		PlayIntegrityVerifier unconfigured = new PlayIntegrityVerifier(
				new PlayIntegrityProperties(null, List.of(), 300, 5), client, Clock.fixed(NOW, ZoneOffset.UTC));

		assertThat(unconfigured.isConfigured()).isFalse();
		assertThat(unconfigured.verify(DEVICE, proof()).getVerdict()).isEqualTo(IntegrityVerdict.UNVERIFIED);
		verifyNoInteractions(client);
	}

	@Test
	@DisplayName("인증서 지문은 콜론 hex·base64url 둘 다 받고, 32바이트가 아니면 설정 오류")
	void digestFormats() {
		assertThat(PlayIntegrityProperties.digestBytes(CERT_COLON_HEX)).hasValueSatisfying(b -> assertThat(b).isEqualTo(CERT));
		assertThat(PlayIntegrityProperties.digestBytes(b64(CERT))).hasValueSatisfying(b -> assertThat(b).isEqualTo(CERT));
		assertThat(new PlayIntegrityProperties(PACKAGE, List.of("AB:CD"), 300, 5).isValidDigests()).isFalse();
	}

	private IntegrityCheck verifyWith(UnaryOperator<ObjectNode> change) {
		given(client.decode(PACKAGE, "token")).willReturn(Optional.of(change.apply(validPayload())));
		return verifier.verify(DEVICE, proof());
	}

	private void assertFailed(UnaryOperator<ObjectNode> change, String reason) {
		IntegrityCheck check = verifyWith(change);
		assertThat(check.getVerdict()).isEqualTo(IntegrityVerdict.FAILED);
		assertThat(check.getReason()).isEqualTo(reason);
	}

	@Test
	@DisplayName("requestHash = base64url(SHA-256(nonce UTF-8)), 패딩 없음 43자 — 앱과 맞추는 고정 값")
	void requestHashRule() {
		assertThat(PlayIntegrityVerifier.requestHash("abc")).isEqualTo("ungWv48Bz-pBQUDeXa4iI7ADYaOWF3qctBD_YfIAFa0");
		assertThat(PlayIntegrityVerifier.requestHash(NONCE)).hasSize(43);
	}

	private static IntegrityProof proof() {
		return IntegrityProof.with().token("token").nonce(NONCE).create();
	}

	/** Google 문서의 tokenPayloadExternal 모양 */
	private static ObjectNode validPayload() {
		JsonNode node = JSON.readTree("""
				{
				  "requestDetails": {"requestPackageName": "%s", "timestampMillis": "%d", "requestHash": "%s"},
				  "appIntegrity": {"appRecognitionVerdict": "PLAY_RECOGNIZED", "packageName": "%s",
				                   "certificateSha256Digest": ["%s"], "versionCode": "42"},
				  "deviceIntegrity": {"deviceRecognitionVerdict": ["MEETS_DEVICE_INTEGRITY", "MEETS_BASIC_INTEGRITY"]},
				  "accountDetails": {"appLicensingVerdict": "LICENSED"}
				}""".formatted(PACKAGE, NOW.minusSeconds(10).toEpochMilli(), PlayIntegrityVerifier.requestHash(NONCE), PACKAGE, b64(CERT)));
		return (ObjectNode) node;
	}

	private static ObjectNode set(ObjectNode payload, String section, String field, String value) {
		((ObjectNode) payload.get(section)).put(field, value);
		return payload;
	}

	private static ObjectNode setLong(ObjectNode payload, long timestampMillis) {
		((ObjectNode) payload.get("requestDetails")).put("timestampMillis", String.valueOf(timestampMillis));
		return payload;
	}

	private static ObjectNode array(ObjectNode payload, String section, String field, String... values) {
		ArrayNode array = ((ObjectNode) payload.get(section)).putArray(field);
		for (String value : values) {
			array.add(value);
		}
		return payload;
	}

	private static ObjectNode deviceVerdicts(ObjectNode payload, String... verdicts) {
		return array(payload, "deviceIntegrity", "deviceRecognitionVerdict", verdicts);
	}

	private static String b64(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
