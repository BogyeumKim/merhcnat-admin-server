package com.app.demo.notification.domain.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** 알림 목록 한 페이지. hasNext 면 nextCursor 로 이어서 조회한다 */
public record NotificationPage(List<Notification> items, boolean hasNext, @Nullable NotificationCursor nextCursor) {
}
