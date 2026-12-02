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

	/** 챌린지 클레임 + iat 를 등록 키로 서명한 JWS compact(ES256, 서명은 R||S 64바이트). 클레임이 작아 보통 500자 안팎 */
	@NotBlank
	@Size(max = 2048)
	private final String jws;

	@Valid
	private final @Nullable DeviceRequest device;

	public BiometricLoginCommand toCommand() {
		DeviceRequest deviceOrMissing = Objects.requireNonNullElse(device, DeviceRequest.MISSING);
		DeviceInfo deviceInfo = deviceOrMissing.toDomain();
		return BiometricLoginCommand.with()
				.challengeId(challengeId)
				.jws(jws)
				.device(deviceInfo)
				.deviceSecret(deviceOrMissing.getDeviceSecret())
				.integrity(deviceOrMissing.integrityProof())
				.create();
	}
}
