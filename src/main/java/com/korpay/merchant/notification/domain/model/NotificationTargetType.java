package com.korpay.merchant.notification.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 알림을 누르면 이동할 대상 종류. key 는 API 값이자 DB(notification.target_type) 값이다. */
@Getter
@RequiredArgsConstructor
public enum NotificationTargetType {
	PAYMENT("payment"),
	SETTLEMENT("settlement"),
	NOTICE("notice");

	private final String key;

	public static Optional<NotificationTargetType> fromKey(String key) {
		return Arrays.stream(values()).filter(type -> type.key.equals(key)).findFirst();
	}
}
