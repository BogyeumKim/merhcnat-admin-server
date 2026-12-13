package com.korpay.merchant.user.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 푸시 설정 갱신 성공 본문 {@code {"updated": true}}(빈 본문이면 앱의 {@code res.json()} 이 실패한다). */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DeviceUpdatedResponse {

	/** 항상 true */
	private final boolean updated;

	public static DeviceUpdatedResponse success() {
		return DeviceUpdatedResponse.with().updated(true).create();
	}
}
