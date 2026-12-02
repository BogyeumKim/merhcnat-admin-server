package com.app.demo.auth.domain;

import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;

/**
 * 생체 로그인 공개키 값 객체. 기기 보안 영역(iOS Secure Enclave / Android Keystore)에서 생체 확인 후에만 쓸 수 있게 만든 EC P-256 키의 공개키다.
 * {@link #parse} 가 형식(X.509 SPKI, base64url)과 곡선(P-256)을 검증하므로(fail-fast) 만들어진 BiometricKey 는 항상 유효하다.
 * 서명은 SHA256withECDSA(DER) 로 확인한다.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricKey {

	/** P-256(secp256r1) 의 군 위수. 다른 곡선의 키를 거부하는 데 쓴다 */
	private static final BigInteger P256_ORDER =
			new BigInteger("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551", 16);

	private static final int P256_FIELD_BITS = 256;

	private final PublicKey publicKey;

	/** SPKI DER 바이트 */
	private final byte[] encoded;

	/** ex) P-256 SPKI base64url → BiometricKey, 형식 불량·다른 곡선·RSA → 400 BIOMETRIC_KEY_INVALID */
	public static BiometricKey parse(String spkiBase64Url) {
		try {
			byte[] der = Base64.getUrlDecoder().decode(spkiBase64Url.strip());
			PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
			if (!(key instanceof ECPublicKey ec) || !isP256(ec.getParams())) {
				throw new BusinessException(AuthErrorCode.BIOMETRIC_KEY_INVALID);
			}
			return new BiometricKey(key, key.getEncoded());
		} catch (IllegalArgumentException | GeneralSecurityException _) {
			throw new BusinessException(AuthErrorCode.BIOMETRIC_KEY_INVALID);
		}
	}

	/** 저장용 키 ID = SPKI DER 의 SHA-256 hex. 클라이언트가 정하지 않는다 */
	public String keyId() {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("SHA-256 을 사용할 수 없습니다", e);
		}
	}

	/** 저장용 SPKI base64url(패딩 없음) */
	public String encodedBase64Url() {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(encoded);
	}

	/** payload 에 대한 SHA256withECDSA(DER, base64url) 서명이 이 키로 만든 것인지. 형식이 깨진 서명도 false */
	public boolean verifies(String payload, String signatureBase64Url) {
		try {
			byte[] signature = Base64.getUrlDecoder().decode(signatureBase64Url.strip());
			Signature verifier = Signature.getInstance("SHA256withECDSA");
			verifier.initVerify(publicKey);
			verifier.update(payload.getBytes(StandardCharsets.UTF_8));
			return verifier.verify(signature);
		} catch (IllegalArgumentException | GeneralSecurityException _) {
			return false;
		}
	}

	private static boolean isP256(ECParameterSpec params) {
		return params.getOrder().equals(P256_ORDER) && params.getCurve().getField().getFieldSize() == P256_FIELD_BITS;
	}
}
