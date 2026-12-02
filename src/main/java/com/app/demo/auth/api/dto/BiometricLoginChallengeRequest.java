package com.app.demo.auth.api.dto;

import com.app.demo.user.domain.DeviceInfo;
import jakarta.validation.Valid;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** 생체 로그인 챌린지 요청(비인증). device 누락은 DEVICE_REQUIRED 로 응답하도록 DeviceInfo 생성 시 검증한다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class BiometricLoginChallengeRequest {

	@Valid
	private final @Nullable DeviceRequest device;

	public DeviceInfo toDevice() {
		return Objects.requireNonNullElse(device, DeviceRequest.MISSING).toDomain();
	}
}
