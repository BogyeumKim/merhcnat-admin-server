package com.korpay.merchant.auth.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.support.exception.BusinessException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 생체 공개키: P-256 SPKI 만 받는다(서명 검증은 BiometricSignatureVerifierTest) */
class BiometricKeyTest {

	private final KeyPair pair = BiometricTestKeys.p256();

	@Test
	@DisplayName("P-256 공개키는 받고, 키 ID 는 서버가 만든 SPKI SHA-256 hex(64자)")
	void parsesP256() {
		BiometricKey key = BiometricKey.parse(BiometricTestKeys.publicKey(pair));

		assertThat(key.keyId()).hasSize(64).matches("[0-9a-f]+");
		assertThat(key.encodedBase64Url()).isEqualTo(BiometricTestKeys.publicKey(pair));
	}

	@Test
	@DisplayName("서명 검증에 쓸 공개키는 받은 SPKI 와 같은 P-256 키다")
	void exposesPublicKey() {
		BiometricKey key = BiometricKey.parse(BiometricTestKeys.publicKey(pair));

		assertThat(key.publicKey().getEncoded()).isEqualTo(pair.getPublic().getEncoded());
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
