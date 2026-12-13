package com.korpay.merchant.auth.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/** 무결성 nonce 발급 요청. deviceId 는 로그인에 보낼 device.deviceId 와 같아야 한다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class IntegrityNonceRequest {

	@NotBlank
	@Size(max = 64)
	private final String deviceId;
}
