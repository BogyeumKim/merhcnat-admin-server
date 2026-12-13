package com.korpay.merchant.notification.domain.model;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 알림 목록 한 페이지. hasNext 면 nextCursor 로 이어서 조회한다 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationPage {

	private final List<Notification> items;

	@Getter(AccessLevel.NONE)
	private final boolean hasNext;

	private final @Nullable NotificationCursor nextCursor;

	public static NotificationPage of(List<Notification> items, boolean hasNext, @Nullable NotificationCursor nextCursor) {
		return new NotificationPage(List.copyOf(items), hasNext, nextCursor);
	}

	public boolean hasNext() {
		return hasNext;
	}
}
