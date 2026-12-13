package com.korpay.merchant.auth.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 발급한 무결성 nonce 와 유효시간(초) */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class IntegrityNonce {

	private final String nonce;

	private final long expiresInSeconds;

	public static IntegrityNonce of(String nonce, long expiresInSeconds) {
		return new IntegrityNonce(nonce, expiresInSeconds);
	}
}
