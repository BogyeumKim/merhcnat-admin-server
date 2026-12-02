package com.app.demo.auth.api.dto;

import com.app.demo.auth.application.BiometricLoginCommand;
import com.app.demo.user.domain.DeviceInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * 생체 로그인 요청(비인증). 기기 비밀키와 무결성 증명은 일반 로그인과 같이 device.deviceSecret · device.integrity 로 보낸다.
 * device 누락은 DEVICE_REQUIRED 로 응답하도록 DeviceInfo 생성 시 검증한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class BiometricLoginRequest {

	@NotBlank
	@Size(max = 64)
	private final String challengeId;

	/** 챌린지 payload 의 SHA256withECDSA(DER) 서명 base64url. P-256 DER 서명은 72바이트(base64url 96자) 이하 */
	@NotBlank
	@Size(max = 200)
	private final String signature;

	@Valid
	private final @Nullable DeviceRequest device;

	public BiometricLoginCommand toCommand() {
		DeviceRequest deviceOrMissing = Objects.requireNonNullElse(device, DeviceRequest.MISSING);
		DeviceInfo deviceInfo = deviceOrMissing.toDomain();
		return BiometricLoginCommand.with()
				.challengeId(challengeId)
				.signature(signature)
				.device(deviceInfo)
				.deviceSecret(deviceOrMissing.getDeviceSecret())
				.integrity(deviceOrMissing.integrityProof())
				.create();
	}
}
