package com.korpay.merchant.notification.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** POST /api/notifications/{id}/read 응답 {read:true} */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ReadResponse {

	private final boolean read;

	public static ReadResponse done() {
		return ReadResponse.with().read(true).create();
	}
}
