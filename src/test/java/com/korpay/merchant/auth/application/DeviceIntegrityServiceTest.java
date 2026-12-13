package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityErrorPolicy;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.auth.infrastructure.integrity.AppAttestVerifier;
import com.korpay.merchant.auth.infrastructure.integrity.DeviceIntegrityVerifier;
import com.korpay.merchant.auth.infrastructure.redis.IntegrityNonceStore;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DeviceIntegrityServiceTest {

	private static final DeviceInfo DEVICE = DeviceInfo.of("device-a", "ANDROID", null, null, null);
	private static final DeviceInfo OTHER_DEVICE = DeviceInfo.of("device-b", "ANDROID", null, null, null);
	private static final DeviceInfo IOS_DEVICE = DeviceInfo.of("device-a", "IOS", null, null, null);

	private final Map<String, String> nonces = new HashMap<>();
	private final IntegrityNonceStore store = inMemoryStore(nonces);
	private final AppAttestVerifier appAttest = mock(AppAttestVerifier.class);

	@Test
	@DisplayName("nonce 는 32바이트 base64url(43자)이고 설정한 유효시간을 돌려준다")
	void issuesNonce() {
		IntegrityNonce nonce = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED).issueNonce("device-a");

		assertThat(nonce.getNonce()).hasSize(43).matches("[A-Za-z0-9_-]+");
		assertThat(nonce.getExpiresInSeconds()).isEqualTo(300);
	}

	@Test
	@DisplayName("nonce 는 한 번만 쓸 수 있다: 두 번째 로그인은 FAILED 로 막힌다")
	void nonceIsSingleUse() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED);
		IntegrityProof proof = proof(service.issueNonce("device-a").getNonce());

		assertThatCode(() -> service.check(DEVICE, proof)).doesNotThrowAnyException();
		assertRejected(() -> service.check(DEVICE, proof), AuthErrorCode.DEVICE_INSECURE);
	}

	@Test
	@DisplayName("다른 기기가 받은 nonce 나 발급하지 않은 nonce 는 FAILED")
	void rejectsForeignOrUnknownNonce() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED);
		String nonce = service.issueNonce("device-a").getNonce();

		assertRejected(() -> service.check(OTHER_DEVICE, proof(nonce)), AuthErrorCode.DEVICE_INSECURE);
		assertRejected(() -> service.check(DEVICE, proof("never-issued")), AuthErrorCode.DEVICE_INSECURE);
	}

	@Test
	@DisplayName("ENFORCE: 무결성 정보 없음(MISSING·구버전 앱)·FAILED·UNVERIFIED(설정 없음)는 400 DEVICE_INSECURE")
	void enforceBlocksNonPassed() {
		assertRejected(() -> service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED).check(DEVICE, null), AuthErrorCode.DEVICE_INSECURE);
		for (IntegrityVerdict verdict : List.of(IntegrityVerdict.FAILED, IntegrityVerdict.UNVERIFIED)) {
			DeviceIntegrityService service = service(IntegrityMode.ENFORCE, verdict);
			String nonce = service.issueNonce("device-a").getNonce();
			assertRejected(() -> service.check(DEVICE, proof(nonce)), AuthErrorCode.DEVICE_INSECURE);
		}
	}

	@Test
	@DisplayName("ENFORCE: 검증기가 없는 플랫폼은 UNVERIFIED 라 막는다")
	void enforceBlocksPlatformWithoutVerifier() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED); // ANDROID 검증기만 있음
		String nonce = service.issueNonce("device-a").getNonce();

		assertRejected(() -> service.check(IOS_DEVICE, proof(nonce)), AuthErrorCode.DEVICE_INSECURE);
	}

	@Test
	@DisplayName("ENFORCE: 미등록 App Attest 키는 DEVICE_ATTESTATION_REQUIRED(앱이 키 등록 후 재시도)")
	void enforceAsksAttestation() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.ATTESTATION_REQUIRED);
		String nonce = service.issueNonce("device-a").getNonce();

		assertRejected(() -> service.check(DEVICE, proof(nonce)), AuthErrorCode.DEVICE_ATTESTATION_REQUIRED);
	}

	@Test
	@DisplayName("ENFORCE 의 검증 서버 장애: 기본 ALLOW 는 통과, BLOCK 은 503 INTEGRITY_CHECK_UNAVAILABLE")
	void verifierErrorPolicy() {
		DeviceIntegrityService allow = service(IntegrityMode.ENFORCE, IntegrityVerdict.ERROR, IntegrityErrorPolicy.ALLOW);
		String first = allow.issueNonce("device-a").getNonce();
		assertThatCode(() -> allow.check(DEVICE, proof(first))).doesNotThrowAnyException();

		DeviceIntegrityService block = service(IntegrityMode.ENFORCE, IntegrityVerdict.ERROR, IntegrityErrorPolicy.BLOCK);
		String second = block.issueNonce("device-a").getNonce();
		assertRejected(() -> block.check(DEVICE, proof(second)), CommonErrorCode.INTEGRITY_CHECK_UNAVAILABLE);
	}

	@Test
	@DisplayName("AUDIT 는 MISSING·FAILED 여도 막지 않는다")
	void auditNeverBlocks() {
		DeviceIntegrityService service = service(IntegrityMode.AUDIT, IntegrityVerdict.FAILED);

		assertThatCode(() -> service.check(DEVICE, null)).doesNotThrowAnyException();
		assertThatCode(() -> service.check(DEVICE, proof("never-issued"))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("OFF 는 검증하지 않고 nonce 도 소진하지 않는다")
	void offSkipsEverything() {
		String nonce = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED).issueNonce("device-a").getNonce();

		service(IntegrityMode.OFF, IntegrityVerdict.FAILED).check(DEVICE, proof(nonce));

		assertThat(nonces).containsKey(nonce);
	}

	@Test
	@DisplayName("키 등록: 이 기기 nonce 로 App Attest 검증에 성공하면 true, 같은 nonce 재사용은 검증기를 부르지 않고 FAILED")
	void attestUsesNonceOnce() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED);
		String nonce = service.issueNonce("device-a").getNonce();
		given(appAttest.attest(eq(Sha256.hex("device-a")), eq("key"), eq(nonce), eq("att"))).willReturn(IntegrityCheck.passed());

		assertThat(service.attest(attestCommand("device-a", nonce))).isTrue();
		assertRejected(() -> service.attest(attestCommand("device-a", nonce)), AuthErrorCode.DEVICE_INSECURE);
	}

	@Test
	@DisplayName("키 등록: 다른 기기의 nonce 는 검증기를 부르지 않는다. AUDIT 는 막지 않고 false")
	void attestRejectsForeignNonce() {
		DeviceIntegrityService service = service(IntegrityMode.AUDIT, IntegrityVerdict.PASSED);
		String nonce = service.issueNonce("device-b").getNonce();

		assertThat(service.attest(attestCommand("device-a", nonce))).isFalse();
		verify(appAttest, never()).attest(anyString(), anyString(), anyString(), anyString());
	}

	@Test
	@DisplayName("키 등록: OFF 는 검증하지 않고 false")
	void attestOff() {
		assertThat(service(IntegrityMode.OFF, IntegrityVerdict.PASSED).attest(attestCommand("device-a", "n"))).isFalse();
		verify(appAttest, never()).attest(anyString(), anyString(), anyString(), anyString());
	}

	private DeviceIntegrityService service(IntegrityMode mode, IntegrityVerdict platformVerdict) {
		return service(mode, platformVerdict, IntegrityErrorPolicy.ALLOW);
	}

	private DeviceIntegrityService service(IntegrityMode mode, IntegrityVerdict platformVerdict, IntegrityErrorPolicy onError) {
		DeviceIntegrityVerifier android = new DeviceIntegrityVerifier() {
			@Override
			public String platform() {
				return "ANDROID";
			}

			@Override
			public boolean isConfigured() {
				return true;
			}

			@Override
			public IntegrityCheck verify(DeviceInfo device, IntegrityProof proof) {
				return platformVerdict == IntegrityVerdict.PASSED ? IntegrityCheck.passed() : IntegrityCheck.of(platformVerdict, "TEST");
			}
		};
		return new DeviceIntegrityService(store, List.of(android), appAttest, new IntegrityProperties(mode, 300, onError));
	}

	private static IntegrityAttestCommand attestCommand(String deviceId, String nonce) {
		return IntegrityAttestCommand.with().deviceId(deviceId).keyId("key").nonce(nonce).attestation("att").create();
	}

	private static IntegrityProof proof(String nonce) {
		return IntegrityProof.with().token("token").nonce(nonce).create();
	}

	private static void assertRejected(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}

	/** GETDEL 처럼 꺼내면서 지우는 저장소 mock */
	private static IntegrityNonceStore inMemoryStore(Map<String, String> nonces) {
		IntegrityNonceStore store = mock(IntegrityNonceStore.class);
		willAnswer(call -> nonces.put(call.getArgument(0), call.getArgument(1))).given(store).save(anyString(), anyString(), any());
		given(store.consume(anyString())).willAnswer(call -> Optional.ofNullable(nonces.remove(call.<String>getArgument(0))));
		return store;
	}
}
