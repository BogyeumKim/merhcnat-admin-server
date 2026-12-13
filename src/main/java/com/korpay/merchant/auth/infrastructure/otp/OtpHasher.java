package com.korpay.merchant.auth.infrastructure.otp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** 서버 비밀키를 쓰는 HMAC-SHA256 OTP 해시. userId 를 함께 바인딩해 다른 사용자의 해시와 섞이지 않게 한다. */
@Component
public class OtpHasher {

	private static final String ALGORITHM = "HmacSHA256";

	private final byte[] secret;

	public OtpHasher(OtpProperties props) {
		this.secret = props.getHashSecret().getBytes(StandardCharsets.UTF_8);
	}

	/** userId 에 바인딩된 해시(hex) */
	public String hash(String userId, String code) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(secret, ALGORITHM));
			return HexFormat.of().formatHex(mac.doFinal((userId + ":" + code).getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("OTP 해시 계산 실패", e);
		}
	}

	/** 상수 시간 비교 (타이밍 공격 방지) */
	public boolean matches(String userId, String code, String storedHash) {
		return MessageDigest.isEqual(
				hash(userId, code).getBytes(StandardCharsets.UTF_8), storedHash.getBytes(StandardCharsets.UTF_8));
	}
}
