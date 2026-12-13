package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.BiometricVerifyCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/** 생체 2단계 인증 요청. 로그인 1단계(MFA_REQUIRED) 응답의 challengeToken·biometric.challengeId 와 그 클레임을 서명한 JWS 를 보낸다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class BiometricVerifyRequest {

	@NotBlank
	@Size(max = 2048)
	private final String challengeToken;

	@NotBlank
	@Size(max = 64)
	private final String challengeId;

	/** biometric.claims + iat 를 등록 키로 서명한 JWS compact(ES256, 서명은 R||S 64바이트). 보통 500자 안팎 */
	@NotBlank
	@Size(max = 2048)
	private final String jws;

	@NotBlank
	@Size(max = 128)
	private final String deviceSecret;

	public BiometricVerifyCommand toCommand() {
		return BiometricVerifyCommand.with()
				.challengeToken(challengeToken)
				.challengeId(challengeId)
				.jws(jws)
				.deviceSecret(deviceSecret)
				.create();
	}
}
