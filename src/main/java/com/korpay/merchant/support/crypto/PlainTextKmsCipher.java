package com.korpay.merchant.support.crypto;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** shortcut: 로컬 DB 의 *_ENC 에 평문이 있어 그대로 돌려준다. kms-crypt jar 가 오면 CryptUtils 구현으로 바꾸고 지운다 */
@Component
class PlainTextKmsCipher implements KmsCipher {

	@Override
	public @Nullable String decrypt(@Nullable String encrypted) {
		if (encrypted == null || encrypted.isBlank()) {
			return null;
		}
		return encrypted;
	}
}
