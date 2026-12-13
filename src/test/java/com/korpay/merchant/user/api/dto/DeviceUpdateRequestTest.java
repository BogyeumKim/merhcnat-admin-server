package com.korpay.merchant.user.api.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 푸시 설정 요청 본문: pushEnabled 와 expoPushToken 조합 검증(JSON → DTO → Bean Validation). */
class DeviceUpdateRequestTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	@Test
	@DisplayName("pushEnabled=false 와 expoPushToken 을 함께 보내면 검증 실패(400 BAD_REQUEST, 필드 pushOffWithoutToken)")
	void offWithTokenIsRejected() {
		Set<ConstraintViolation<DeviceUpdateRequest>> violations =
				validate("{\"deviceSecret\":\"s\",\"pushEnabled\":false,\"expoPushToken\":\"ExponentPushToken[a]\"}");

		assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("pushOffWithoutToken");
	}

	@Test
	@DisplayName("알림 끔만, 토큰만(true 포함), 둘 다 생략은 통과하고 명령에 그대로 담긴다")
	void validCombinations() {
		DeviceUpdateRequest off = read("{\"deviceSecret\":\"s\",\"pushEnabled\":false}");
		assertThat(VALIDATOR.validate(off)).isEmpty();
		assertThat(off.toCommand().isPushDisabled()).isTrue();

		DeviceUpdateRequest on = read("{\"deviceSecret\":\"s\",\"pushEnabled\":true,\"expoPushToken\":\"ExponentPushToken[a]\"}");
		assertThat(VALIDATOR.validate(on)).isEmpty();
		assertThat(on.toCommand().isPushDisabled()).isFalse();
		assertThat(on.toCommand().getExpoPushToken()).isEqualTo("ExponentPushToken[a]");

		DeviceUpdateRequest tokenOnly = read("{\"deviceSecret\":\"s\",\"expoPushToken\":\"ExponentPushToken[a]\"}");
		assertThat(VALIDATOR.validate(tokenOnly)).isEmpty();
		assertThat(tokenOnly.toCommand().isPushDisabled()).isFalse();

		DeviceUpdateRequest nothing = read("{\"deviceSecret\":\"s\"}");
		assertThat(VALIDATOR.validate(nothing)).isEmpty();
		assertThat(nothing.toCommand().isPushDisabled()).isFalse();
		assertThat(nothing.toCommand().getExpoPushToken()).isNull();
	}

	private static Set<ConstraintViolation<DeviceUpdateRequest>> validate(String json) {
		return VALIDATOR.validate(read(json));
	}

	private static DeviceUpdateRequest read(String json) {
		return JSON.readValue(json, DeviceUpdateRequest.class);
	}
}
