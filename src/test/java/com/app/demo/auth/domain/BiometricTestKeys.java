package com.app.demo.auth.domain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import lombok.experimental.UtilityClass;

/** 테스트용 기기 키: 앱(Secure Enclave / Keystore)이 하는 일을 흉내 내 키를 만들고 SHA256withECDSA(DER)로 서명한다 */
@UtilityClass
public class BiometricTestKeys {

	public KeyPair ecKeyPair(String curve) {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
			generator.initialize(new ECGenParameterSpec(curve));
			return generator.generateKeyPair();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	public KeyPair p256() {
		return ecKeyPair("secp256r1");
	}

	/** 공개키 SPKI base64url */
	public String publicKey(KeyPair pair) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(pair.getPublic().getEncoded());
	}

	/** payload 의 SHA256withECDSA(DER) 서명 base64url */
	public String sign(KeyPair pair, String payload) {
		try {
			Signature signer = Signature.getInstance("SHA256withECDSA");
			signer.initSign(pair.getPrivate());
			signer.update(payload.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
