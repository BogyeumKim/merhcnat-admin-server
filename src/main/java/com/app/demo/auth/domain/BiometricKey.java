package com.app.demo.auth.domain;

import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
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
 * 서명(JWS ES256) 확인은 {@link BiometricSignatureVerifier} 가 이 키의 {@link #publicKey()} 로 한다.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricKey {

	/** P-256(secp256r1) 의 군 위수. 다른 곡선의 키를 거부하는 데 쓴다 */
	private static final BigInteger P256_ORDER =
			new BigInteger("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551", 16);

	private static final int P256_FIELD_BITS = 256;

	/** 앱 응답·감사 로그에 쓰는 키 ID 앞부분 길이(hex 8글자 = 4바이트) */
	private static final int SHORT_ID_LENGTH = 8;

	/** P-256 공개키 */
	private final ECPublicKey publicKey;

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
			return new BiometricKey(ec, ec.getEncoded());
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

	/**
	 * 키 ID(SPKI DER SHA-256 소문자 hex 64자)의 앞 8글자. 로그인 응답(biometricKeyId·biometric.keyId)과 감사 로그(key)가 같은 규칙을 쓴다.
	 * 앱은 자기 공개키로 같은 값을 계산해 서버에 등록된 키와 비교한다.
	 */
	public static String shortId(String keyId) {
		return keyId.substring(0, Math.min(SHORT_ID_LENGTH, keyId.length()));
	}

	/** 저장용 SPKI base64url(패딩 없음) */
	public String encodedBase64Url() {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(encoded);
	}

	/** 서명 검증에 쓸 P-256 공개키 */
	public ECPublicKey publicKey() {
		return publicKey;
	}

	private static boolean isP256(ECParameterSpec params) {
		return params.getOrder().equals(P256_ORDER) && params.getCurve().getField().getFieldSize() == P256_FIELD_BITS;
	}
}
