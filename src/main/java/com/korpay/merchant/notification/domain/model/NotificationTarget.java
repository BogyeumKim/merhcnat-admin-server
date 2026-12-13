package com.korpay.merchant.notification.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 알림을 누르면 이동할 대상(예: 결제 상세, 공지) */
@Getter
@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
public class NotificationTarget {

	private final NotificationTargetType type;

	private final String id;
}
