package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.IntegrityAttestCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/**
 * iOS App Attest 키 등록 요청. deviceId 는 nonce 를 받을 때·로그인 때와 같은 값.
 * keyId = DCAppAttestService.generateKey() 결과, attestation = attestKey(keyId, clientDataHash: SHA256(UTF-8 nonce)) 결과의 base64.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class IntegrityAttestRequest {

	@NotBlank
	@Size(max = 64)
	private final String deviceId;

	@NotBlank
	@Size(max = 256)
	private final String keyId;

	@NotBlank
	@Size(max = 64)
	private final String nonce;

	@NotBlank
	@Size(max = 16384)
	private final String attestation;

	public IntegrityAttestCommand toCommand() {
		return IntegrityAttestCommand.with()
				.deviceId(deviceId)
				.keyId(keyId)
				.nonce(nonce)
				.attestation(attestation)
				.create();
	}
}
