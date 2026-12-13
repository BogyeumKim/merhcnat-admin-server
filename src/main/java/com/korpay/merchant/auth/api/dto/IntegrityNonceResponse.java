package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.IntegrityNonce;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 무결성 nonce 발급 성공(200) 본문. nonce 는 일회용이고 expiresInSeconds 안에 로그인해야 한다. */
@JsonPropertyOrder({"nonce", "expiresInSeconds"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class IntegrityNonceResponse {

	private final String nonce;

	private final long expiresInSeconds;

	public static IntegrityNonceResponse from(IntegrityNonce n) {
		return IntegrityNonceResponse.with()
				.nonce(n.getNonce())
				.expiresInSeconds(n.getExpiresInSeconds())
				.create();
	}
}
