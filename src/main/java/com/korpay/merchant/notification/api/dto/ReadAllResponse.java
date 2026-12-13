package com.korpay.merchant.notification.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** POST /api/notifications/read-all 응답. 이번에 읽음으로 바뀐 건수(이미 읽은 알림은 세지 않음) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ReadAllResponse {

	private final int updatedCount;

	public static ReadAllResponse from(int updatedCount) {
		return ReadAllResponse.with().updatedCount(updatedCount).create();
	}
}
