package com.korpay.merchant.auth.infrastructure.integrity;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.auth.infrastructure.persistence.AppAttestKeyStore;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.webauthn4j.appattest.DeviceCheckManager;
import com.webauthn4j.appattest.authenticator.DCAppleDeviceImpl;
import com.webauthn4j.appattest.data.DCAssertionData;
import com.webauthn4j.appattest.data.DCAssertionParameters;
import com.webauthn4j.appattest.data.DCAssertionRequest;
import com.webauthn4j.appattest.data.DCAttestationData;
import com.webauthn4j.appattest.data.DCAttestationParameters;
import com.webauthn4j.appattest.data.DCAttestationRequest;
import com.webauthn4j.appattest.server.DCServerProperty;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.exception.DataConversionException;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.extension.authenticator.AuthenticationExtensionAuthenticatorOutput;
import com.webauthn4j.verifier.exception.MaliciousCounterValueException;
import com.webauthn4j.verifier.exception.VerificationException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * iOS App Attest 검증(webauthn4j-appattest, 신뢰 루트는 {@link AppAttestConfig}).
 * <ol>
 *   <li>키 등록(attestation, 키마다 한 번): Apple App Attestation Root CA 체인, nonce 확장 = SHA256(authData‖clientDataHash),
 *       rpIdHash = SHA256(TeamID.bundleId), aaguid = 환경(appattest / appattestdevelop), 키 ID = SHA256(공개키), 카운터 0.</li>
 *   <li>로그인(assertion, 매번): 등록된 공개키로 서명(SHA256(authenticatorData‖clientDataHash)), rpIdHash, 카운터 증가.</li>
 * </ol>
 * clientDataHash 는 서버가 SHA256(UTF-8 nonce) 로 직접 계산한다(앱도 같은 값을 attestKey·generateAssertion 에 넣는다).
 */
@Component
@RequiredArgsConstructor
public class AppAttestVerifier implements DeviceIntegrityVerifier {

	/** 카운터가 저장된 값보다 크지 않음 = 재전송(replay)된 assertion */
	private static final String COUNTER_NOT_INCREASED = "COUNTER_NOT_INCREASED";

	private final AppAttestProperties props;
	private final AppAttestKeyStore keys;
	private final Clock clock;
	private final DeviceCheckManager manager;
	private final AttestedCredentialDataConverter credentialConverter =
			new AttestedCredentialDataConverter(DeviceCheckManager.createObjectConverter());

	@Override
	public String platform() {
		return "IOS";
	}

	@Override
	public boolean isConfigured() {
		return props.isConfigured();
	}

	/**
	 * 키 등록. nonce 소진·기기 일치는 호출자가 확인했다. 성공하면 키를 이 기기(ID 해시)에 묶어 저장한다.
	 * ex) 정상 attestation → PASSED, 다른 앱·위조 체인 → FAILED(사유 = 검증 예외 이름)
	 */
	public IntegrityCheck attest(String deviceIdHash, String keyId, String nonce, String attestation) {
		if (!isConfigured()) {
			return IntegrityCheck.of(IntegrityVerdict.UNVERIFIED, "NOT_CONFIGURED");
		}
		Optional<byte[]> keyIdBytes = decode(keyId);
		Optional<byte[]> attestationBytes = decode(attestation);
		if (keyIdBytes.isEmpty() || attestationBytes.isEmpty()) {
			return IntegrityCheck.failed("BAD_ENCODING");
		}
		byte[] clientDataHash = clientDataHash(nonce);
		Optional<AttestedCredentialData> credential;
		try {
			DCAttestationData data = manager.validate(new DCAttestationRequest(keyIdBytes.get(), attestationBytes.get(), clientDataHash),
					new DCAttestationParameters(serverProperty(clientDataHash)));
			credential = credentialOf(data);
		} catch (DataConversionException | VerificationException | IllegalArgumentException e) {
			return IntegrityCheck.failed(e.getClass().getSimpleName());
		}
		if (credential.isEmpty()) {
			return IntegrityCheck.failed("NO_CREDENTIAL");
		}
		keys.save(canonical(keyIdBytes.get()), deviceIdHash, credentialConverter.convert(credential.get()),
				props.getEnvironment().name(), LocalDateTime.now(clock));
		return IntegrityCheck.passed();
	}

	/** 로그인 assertion. proof.keyId = 등록한 키 ID, proof.token = assertion(base64) */
	@Override
	public IntegrityCheck verify(DeviceInfo device, IntegrityProof proof) {
		if (!isConfigured()) {
			return IntegrityCheck.of(IntegrityVerdict.UNVERIFIED, "NOT_CONFIGURED");
		}
		String keyId = proof.getKeyId();
		if (keyId == null) {
			return IntegrityCheck.failed("KEY_ID_MISSING");
		}
		Optional<byte[]> keyIdBytes = decode(keyId);
		Optional<byte[]> assertion = decode(proof.getToken());
		if (keyIdBytes.isEmpty() || assertion.isEmpty()) {
			return IntegrityCheck.failed("BAD_ENCODING");
		}
		String storedKeyId = canonical(keyIdBytes.get());
		Optional<AppAttestKey> key = keys.find(storedKeyId);
		if (key.isEmpty()) {
			return IntegrityCheck.of(IntegrityVerdict.ATTESTATION_REQUIRED, "KEY_NOT_ATTESTED");
		}
		if (!key.get().getDeviceIdHash().equals(Sha256.hex(device.getDeviceId()))) {
			return IntegrityCheck.failed("KEY_DEVICE_MISMATCH");
		}
		return verifyAssertion(storedKeyId, keyIdBytes.get(), assertion.get(), proof.getNonce(), key.get());
	}

	private IntegrityCheck verifyAssertion(String storedKeyId, byte[] keyIdBytes, byte[] assertion, String nonce, AppAttestKey key) {
		byte[] clientDataHash = clientDataHash(nonce);
		long signCount;
		try {
			AttestedCredentialData credential = credentialConverter.convert(key.getCredentialData());
			DCAppleDeviceImpl appleDevice = new DCAppleDeviceImpl(credential, null, key.getSignCount(), null);
			DCAssertionData data = manager.validate(new DCAssertionRequest(keyIdBytes, assertion, clientDataHash),
					new DCAssertionParameters(serverProperty(clientDataHash), appleDevice));
			signCount = signCountOf(data);
		} catch (MaliciousCounterValueException e) {
			return IntegrityCheck.failed(COUNTER_NOT_INCREASED);
		} catch (DataConversionException | VerificationException | IllegalArgumentException e) {
			return IntegrityCheck.failed(e.getClass().getSimpleName());
		}
		if (!keys.advanceCounter(storedKeyId, signCount, LocalDateTime.now(clock))) {
			return IntegrityCheck.failed(COUNTER_NOT_INCREASED); // 동시에 같은 카운터로 온 두 요청 중 늦은 쪽
		}
		return IntegrityCheck.passed();
	}

	private static long signCountOf(DCAssertionData data) {
		AuthenticatorData<AuthenticationExtensionAuthenticatorOutput> authenticatorData = data.getAuthenticatorData();
		return authenticatorData == null ? 0 : authenticatorData.getSignCount();
	}

	private static Optional<AttestedCredentialData> credentialOf(DCAttestationData data) {
		AttestationObject attestationObject = data.getAttestationObject();
		return attestationObject == null ? Optional.empty()
				: Optional.ofNullable(attestationObject.getAuthenticatorData().getAttestedCredentialData());
	}

	private DCServerProperty serverProperty(byte[] clientDataHash) {
		return new DCServerProperty(props.getTeamId(), props.getBundleId(), clientDataHash);
	}

	private static byte[] clientDataHash(String nonce) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** 표준 base64·base64url(패딩 유무 무관)을 받는다. 잘못된 문자열이면 empty */
	private static Optional<byte[]> decode(@Nullable String value) {
		if (value == null || value.isBlank()) {
			return Optional.empty();
		}
		try {
			return Optional.of(Base64.getDecoder().decode(value.strip().replace('-', '+').replace('_', '/')));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	private static String canonical(byte[] keyId) {
		return Base64.getEncoder().encodeToString(keyId);
	}
}
