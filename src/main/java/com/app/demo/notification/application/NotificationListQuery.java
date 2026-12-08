package com.app.demo.notification.application;

import com.app.demo.notification.domain.model.NotificationCategory;
import com.app.demo.notification.domain.model.NotificationCursor;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 알림 목록 조회 조건. category·cursor 가 null 이면 전체·첫 페이지 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationListQuery {

	private final @Nullable NotificationCategory category;

	private final @Nullable NotificationCursor cursor;

	private final int size;
}
