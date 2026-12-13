package com.korpay.merchant.support.security;

import java.util.Base64;
import lombok.experimental.UtilityClass;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;

/** 추측할 수 없는 일회용 값(nonce·챌린지 ID·기기 비밀키): Spring Security 키 생성기(SecureRandom)로 256bit → base64url(패딩 없음, 43자). */
@UtilityClass
public class RandomTokens {

	private static final int BYTES = 32;
	private static final StringKeyGenerator GENERATOR =
			new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), BYTES);

	public static String newToken() {
		return GENERATOR.generateKey();
	}
}
