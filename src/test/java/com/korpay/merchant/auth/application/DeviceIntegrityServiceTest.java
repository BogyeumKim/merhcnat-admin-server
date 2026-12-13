package com.korpay.merchant.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;

import com.korpay.merchant.auth.infrastructure.redis.IntegrityNonceStore;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DeviceIntegrityServiceTest {

	private static final DeviceInfo DEVICE = DeviceInfo.of("device-a", "ANDROID", null, null, null);
	private static final DeviceInfo OTHER_DEVICE = DeviceInfo.of("device-b", "ANDROID", null, null, null);

	private final Map<String, String> nonces = new HashMap<>();
	private final IntegrityNonceStore store = inMemoryStore(nonces);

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
		assertInsecure(() -> service.check(DEVICE, proof));
	}

	@Test
	@DisplayName("다른 기기가 받은 nonce 나 발급하지 않은 nonce 는 FAILED")
	void rejectsForeignOrUnknownNonce() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED);
		String nonce = service.issueNonce("device-a").getNonce();

		assertInsecure(() -> service.check(OTHER_DEVICE, proof(nonce)));
		assertInsecure(() -> service.check(DEVICE, proof("never-issued")));
	}

	@Test
	@DisplayName("ENFORCE: 무결성 정보가 없거나(MISSING) 플랫폼 판정이 FAILED 면 400 DEVICE_INSECURE")
	void enforceBlocksMissingAndFailed() {
		assertInsecure(() -> service(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED).check(DEVICE, null));

		DeviceIntegrityService failing = service(IntegrityMode.ENFORCE, IntegrityVerdict.FAILED);
		String nonce = failing.issueNonce("device-a").getNonce();
		assertInsecure(() -> failing.check(DEVICE, proof(nonce)));
	}

	@Test
	@DisplayName("ENFORCE 라도 실제 검증기가 없으면(UNVERIFIED) 통과한다")
	void enforcePassesUnverified() {
		DeviceIntegrityService service = service(IntegrityMode.ENFORCE, IntegrityVerdict.UNVERIFIED);
		String nonce = service.issueNonce("device-a").getNonce();

		assertThatCode(() -> service.check(DEVICE, proof(nonce))).doesNotThrowAnyException();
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

	private DeviceIntegrityService service(IntegrityMode mode, IntegrityVerdict platformVerdict) {
		return new DeviceIntegrityService(store, (platform, proof) -> platformVerdict, new IntegrityProperties(mode, 300));
	}

	private static IntegrityProof proof(String nonce) {
		return IntegrityProof.with().token("token").nonce(nonce).create();
	}

	private static void assertInsecure(ThrowingCallable call) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.DEVICE_INSECURE));
	}

	/** GETDEL 처럼 꺼내면서 지우는 저장소 mock */
	private static IntegrityNonceStore inMemoryStore(Map<String, String> nonces) {
		IntegrityNonceStore store = mock(IntegrityNonceStore.class);
		willAnswer(call -> nonces.put(call.getArgument(0), call.getArgument(1))).given(store).save(anyString(), anyString(), any());
		given(store.consume(anyString())).willAnswer(call -> Optional.ofNullable(nonces.remove(call.<String>getArgument(0))));
		return store;
	}
}
