package com.korpay.merchant.support.crypto;

import org.jspecify.annotations.Nullable;

/**
 * KMS 암호문 컬럼(*_ENC) 복호화(기존 MMS 와 같은 키·방식).
 * 운영 구현은 MMS kms-crypt jar 의 CryptUtils 로 한다(설정이 JVM 전역 static 이라 빈 하나에서만 configure,
 * 라이브러리 예외는 IllegalStateException 으로 바꾼다).
 */
public interface KmsCipher {

	/** 암호문을 복호화한다. null·공백이면 null 이다. */
	@Nullable String decrypt(@Nullable String encrypted);
}
