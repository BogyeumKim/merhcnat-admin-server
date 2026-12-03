package com.app.demo.auth.domain;

/** OTP 해시·비교. 6자리는 단순 SHA 로는 역산이 쉬워 키 기반(HMAC) 해시를 쓴다. */
public interface OtpHasher {

	/** userId 에 바인딩된 해시(hex) */
	String hash(String userId, String code);

	/** 상수 시간 비교 (타이밍 공격 방지) */
	boolean matches(String userId, String code, String storedHash);
}
