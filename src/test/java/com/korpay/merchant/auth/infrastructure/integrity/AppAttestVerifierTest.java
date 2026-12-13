package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.auth.infrastructure.integrity.AppAttestProperties.AppAttestEnvironment;
import com.korpay.merchant.auth.infrastructure.persistence.AppAttestKeyStore;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;

/** 테스트 전용 루트로 만든 체인(FakeAppAttestDevice)으로 App Attest attestation·assertion 검증 규칙을 확인한다 */
class AppAttestVerifierTest {

	private static final String DEVICE_ID = "ios-device-a";
	private static final DeviceInfo DEVICE = DeviceInfo.of(DEVICE_ID, "IOS", null, null, null);
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T03:00:00Z"), ZoneOffset.UTC);

	private final Map<String, AppAttestKey> stored = new HashMap<>();
	private final AppAttestKeyStore keys = inMemoryKeys(stored);
	private final FakeAppAttestDevice device = new FakeAppAttestDevice(false);
	private final AppAttestVerifier verifier = verifier(device, AppAttestEnvironment.DEVELOPMENT);

	@Test
	@DisplayName("키 등록 → 매 로그인 assertion: 체인·nonce·rpId·서명·카운터가 맞으면 PASSED, 카운터가 저장된다")
	void attestThenAssert() {
		IntegrityCheck first = attest("nonce-1");
		assertThat(first.getVerdict()).as(String.valueOf(first.getReason())).isEqualTo(IntegrityVerdict.PASSED);
		assertThat(stored.get(device.keyId()).getDeviceIdHash()).isEqualTo(Sha256.hex(DEVICE_ID));

		assertThat(login("nonce-2", device.assertion("nonce-2")).getVerdict()).isEqualTo(IntegrityVerdict.PASSED);
		assertThat(login("nonce-3", device.assertion("nonce-3")).getVerdict()).isEqualTo(IntegrityVerdict.PASSED);
		assertThat(stored.get(device.keyId()).getSignCount()).isEqualTo(2);
	}

	@Test
	@DisplayName("attestation: 다른 nonce·다른 앱(rpId)·다른 환경(aaguid)·모르는 루트는 FAILED 이고 저장하지 않는다")
	void attestationRejections() {
		String attestation = device.attest("nonce-1", FakeAppAttestDevice.TEAM_ID, FakeAppAttestDevice.BUNDLE_ID);
		assertFailed(verifier.attest(Sha256.hex(DEVICE_ID), device.keyId(), "other-nonce", attestation));

		String otherApp = device.attest("nonce-1", FakeAppAttestDevice.TEAM_ID, "com.evil.app");
		assertFailed(verifier.attest(Sha256.hex(DEVICE_ID), device.keyId(), "nonce-1", otherApp));

		AppAttestVerifier production = verifier(device, AppAttestEnvironment.PRODUCTION);
		assertFailed(production.attest(Sha256.hex(DEVICE_ID), device.keyId(), "nonce-1", attestation));

		AppAttestVerifier otherRoot = verifier(new FakeAppAttestDevice(false), AppAttestEnvironment.DEVELOPMENT);
		assertFailed(otherRoot.attest(Sha256.hex(DEVICE_ID), device.keyId(), "nonce-1", attestation));

		assertFailed(verifier.attest(Sha256.hex(DEVICE_ID), "AAAA", "nonce-1", attestation)); // 키 ID 불일치
		assertFailed(verifier.attest(Sha256.hex(DEVICE_ID), device.keyId(), "nonce-1", "not base64 !!"));
		assertThat(stored).isEmpty();
	}

	@Test
	@DisplayName("assertion: 미등록 키는 ATTESTATION_REQUIRED, 다른 기기·다른 nonce·재전송(카운터 그대로)은 FAILED")
	void assertionRejections() {
		assertThat(login("n", device.assertion("n")).getVerdict()).isEqualTo(IntegrityVerdict.ATTESTATION_REQUIRED);

		attest("nonce-1");
		String replayed = device.assertion("nonce-2");
		assertThat(login("nonce-2", replayed).getVerdict()).isEqualTo(IntegrityVerdict.PASSED);

		assertThat(login("nonce-2", replayed).getReason()).isEqualTo("COUNTER_NOT_INCREASED");
		assertFailed(login("nonce-3", device.assertion("nonce-other")));
		assertThat(verifier.verify(DeviceInfo.of("ios-device-b", "IOS", null, null, null), proof("nonce-4", device.assertion("nonce-4"), device.keyId()))
				.getReason()).isEqualTo("KEY_DEVICE_MISMATCH");
		assertThat(verifier.verify(DEVICE, proof("nonce-5", device.assertion("nonce-5"), null)).getReason()).isEqualTo("KEY_ID_MISSING");
	}

	@Test
	@DisplayName("다른 키로 서명한 assertion 은 FAILED")
	void foreignSignature() {
		attest("nonce-1");
		FakeAppAttestDevice attacker = new FakeAppAttestDevice(false);

		assertFailed(login("nonce-2", attacker.assertion("nonce-2")));
	}

	@Test
	@DisplayName("Team ID·bundle ID 가 없으면 UNVERIFIED")
	void unconfigured() {
		AppAttestVerifier unconfigured = new AppAttestVerifier(new AppAttestProperties(null, null, AppAttestEnvironment.PRODUCTION), keys, CLOCK,
				AppAttestConfig.newManager(device.root(), true));

		assertThat(unconfigured.isConfigured()).isFalse();
		assertThat(unconfigured.verify(DEVICE, proof("n", "t", "k")).getVerdict()).isEqualTo(IntegrityVerdict.UNVERIFIED);
	}

	private IntegrityCheck attest(String nonce) {
		String attestation = device.attest(nonce, FakeAppAttestDevice.TEAM_ID, FakeAppAttestDevice.BUNDLE_ID);
		return verifier.attest(Sha256.hex(DEVICE_ID), device.keyId(), nonce, attestation);
	}

	private IntegrityCheck login(String nonce, String assertion) {
		return verifier.verify(DEVICE, proof(nonce, assertion, device.keyId()));
	}

	private static IntegrityProof proof(String nonce, String token, @Nullable String keyId) {
		return IntegrityProof.with().nonce(nonce).token(token).keyId(keyId).create();
	}

	private static void assertFailed(IntegrityCheck check) {
		assertThat(check.getVerdict()).isEqualTo(IntegrityVerdict.FAILED);
	}

	private AppAttestVerifier verifier(FakeAppAttestDevice trusted, AppAttestEnvironment environment) {
		return new AppAttestVerifier(new AppAttestProperties(FakeAppAttestDevice.TEAM_ID, FakeAppAttestDevice.BUNDLE_ID, environment), keys, CLOCK,
				AppAttestConfig.newManager(trusted.root(), environment == AppAttestEnvironment.PRODUCTION));
	}

	/** device_attest_key 와 같은 규칙(재등록 덮어쓰기, 카운터는 클 때만)의 메모리 저장소 */
	private static AppAttestKeyStore inMemoryKeys(Map<String, AppAttestKey> stored) {
		AppAttestKeyStore keys = mock(AppAttestKeyStore.class);
		willAnswer(call -> stored.put(call.getArgument(0), AppAttestKey.of(call.getArgument(1), call.getArgument(2), 0)))
				.given(keys).save(anyString(), anyString(), any(), anyString(), any());
		given(keys.find(anyString())).willAnswer(call -> Optional.ofNullable(stored.get(call.<String>getArgument(0))));
		given(keys.advanceCounter(anyString(), anyLong(), any())).willAnswer(call -> {
			AppAttestKey key = stored.get(call.<String>getArgument(0));
			long signCount = call.getArgument(1);
			if (key == null || key.getSignCount() >= signCount) {
				return false;
			}
			stored.put(call.getArgument(0), AppAttestKey.of(key.getDeviceIdHash(), key.getCredentialData(), signCount));
			return true;
		});
		return keys;
	}
}
