package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.domain.model.IntegrityProof;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** 로그인 device.integrity. Android 토큰의 requestHash 는 base64url(SHA-256(nonce)), iOS assertion 은 SHA-256(nonce) 에 서명. token·nonce 는 Logbook 에서 가린다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class IntegrityRequest {

	/** Android: Play Integrity 토큰 / iOS: App Attest attestation·assertion(base64) */
	@NotBlank
	@Size(max = 16384)
	private final String token;

	/** {@code POST /api/auth/integrity/nonce} 로 받은 값 */
	@NotBlank
	@Size(max = 64)
	private final String nonce;

	/** iOS App Attest 키 ID. Android 는 보내지 않는다 */
	@Size(max = 256)
	private final @Nullable String keyId;

	public IntegrityProof toDomain() {
		return IntegrityProof.with().token(token).nonce(nonce).keyId(keyId).create();
	}
}
