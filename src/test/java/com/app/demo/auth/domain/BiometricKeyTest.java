package com.app.demo.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 생체 공개키: P-256 SPKI 만 받고, 서명은 SHA256withECDSA(DER) 로 확인한다 */
class BiometricKeyTest {

	private static final String PAYLOAD = "BIO1|LOGIN|challenge|device-hash|1764633600|app.demo.merchant";

	private final KeyPair pair = BiometricTestKeys.p256();

	@Test
	@DisplayName("P-256 공개키는 받고, 키 ID 는 서버가 만든 SPKI SHA-256 hex(64자)")
	void parsesP256() {
		BiometricKey key = BiometricKey.parse(BiometricTestKeys.publicKey(pair));

		assertThat(key.keyId()).hasSize(64).matches("[0-9a-f]+");
		assertThat(key.encodedBase64Url()).isEqualTo(BiometricTestKeys.publicKey(pair));
	}

	@Test
	@DisplayName("그 키로 만든 서명만 통과한다(다른 payload·다른 키·깨진 서명은 false)")
	void verifiesSignature() {
		BiometricKey key = BiometricKey.parse(BiometricTestKeys.publicKey(pair));
		String signature = BiometricTestKeys.sign(pair, PAYLOAD);

		assertThat(key.verifies(PAYLOAD, signature)).isTrue();
		assertThat(key.verifies(PAYLOAD + "x", signature)).isFalse();
		assertThat(key.verifies(PAYLOAD, BiometricTestKeys.sign(BiometricTestKeys.p256(), PAYLOAD))).isFalse();
		assertThat(key.verifies(PAYLOAD, "not-base64!!")).isFalse();
		assertThat(key.verifies(PAYLOAD, "AAAA")).isFalse();
	}

	@Test
	@DisplayName("다른 곡선(P-384)·RSA·깨진 값은 400 BIOMETRIC_KEY_INVALID")
	void rejectsOtherKeys() throws GeneralSecurityException {
		KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
		rsa.initialize(2048);
		String rsaKey = Base64.getUrlEncoder().withoutPadding().encodeToString(rsa.generateKeyPair().getPublic().getEncoded());

		assertInvalid(BiometricTestKeys.publicKey(BiometricTestKeys.ecKeyPair("secp384r1")));
		assertInvalid(rsaKey);
		assertInvalid("not-a-key");
		assertInvalid("AAAA");
	}

	private static void assertInvalid(String publicKey) {
		assertThatThrownBy(() -> BiometricKey.parse(publicKey)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.BIOMETRIC_KEY_INVALID));
	}
}
