package com.korpay.merchant.notification.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 알림 종류. key 는 API 값이자 DB(notification.category) 값이다. */
@Getter
@RequiredArgsConstructor
public enum NotificationCategory {
	PAYMENT("payment"),
	SETTLEMENT("settlement"),
	NOTICE("notice"),
	SECURITY("security");

	private final String key;

	public static Optional<NotificationCategory> fromKey(String key) {
		return Arrays.stream(values()).filter(category -> category.key.equals(key)).findFirst();
	}
}
