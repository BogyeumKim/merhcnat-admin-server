package com.app.demo.user.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 푸시 토큰 갱신 요청. 보낸 필드만 갱신한다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DeviceUpdateCommand {

	/** 로그인 완료 때 받은 기기 비밀키 */
	private final String deviceSecret;

	/** 새 푸시 토큰. 없으면 갱신하지 않는다 */
	private final @Nullable String expoPushToken;
}
