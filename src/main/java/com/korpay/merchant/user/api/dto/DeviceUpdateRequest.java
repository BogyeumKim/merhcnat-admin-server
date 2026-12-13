package com.korpay.merchant.user.api.dto;

import com.korpay.merchant.user.application.DeviceUpdateCommand;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * 푸시 설정 갱신 요청. 보낸 필드만 반영한다.
 * <ul>
 *   <li>{@code expoPushToken} 만 보냄(pushEnabled 생략 또는 true) → 푸시 토큰 저장</li>
 *   <li>{@code pushEnabled: false} → 이 기기의 푸시 토큰을 지운다(기기 알림 권한이 꺼진 경우). 토큰을 함께 보내면 400</li>
 *   <li>둘 다 생략 → 변경 없음</li>
 * </ul>
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class DeviceUpdateRequest {

	/** 로그인 완료 때 받은 기기 비밀키. 이 기기가 실제 등록 기기임을 증명한다 */
	@NotBlank
	@Size(max = 128)
	private final String deviceSecret;

	@Size(max = 255)
	private final @Nullable String expoPushToken;

	/** 기기 알림 권한. false 면 푸시 토큰을 지운다. 생략하면 토큰 저장 여부는 expoPushToken 으로만 정한다 */
	private final @Nullable Boolean pushEnabled;

	/** 알림을 끈다면서 토큰을 함께 보내는 모순 요청은 받지 않는다(실수로 지우거나 저장하지 않게) */
	@AssertTrue(message = "pushEnabled 가 false 면 expoPushToken 을 함께 보낼 수 없습니다")
	public boolean isPushOffWithoutToken() {
		return !Boolean.FALSE.equals(pushEnabled) || expoPushToken == null;
	}

	public DeviceUpdateCommand toCommand() {
		return DeviceUpdateCommand.with()
				.deviceSecret(deviceSecret)
				.expoPushToken(expoPushToken)
				.pushEnabled(pushEnabled)
				.create();
	}
}
