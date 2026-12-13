package com.korpay.merchant.auth.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** iOS App Attest 키 등록: 기기 ID, 키 ID(generateKey), 서버 nonce, attestation(attestKey 결과 base64) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class IntegrityAttestCommand {

	private final String deviceId;

	private final String keyId;

	private final String nonce;

	private final String attestation;
}
