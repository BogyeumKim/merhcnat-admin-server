package com.korpay.merchant.auth.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 앱이 로그인에 실어 보낸 무결성 증명. token·nonce 는 로그에 남기지 않는다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class IntegrityProof {

	/** Android: Play Integrity 토큰 / iOS: App Attest attestation·assertion */
	private final String token;

	/** 서버가 발급한 일회용 nonce ({@code POST /api/auth/integrity/nonce}) */
	private final String nonce;

	/** iOS App Attest 키 ID. Android 는 null */
	private final @Nullable String keyId;
}
