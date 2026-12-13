package com.korpay.merchant.notification.domain.model;

import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 알림함의 알림 한 건(수신 사용자 한 명의 행). title·body 는 서버가 만든 한국어 문장이다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Notification {

	private final long id;

	private final NotificationCategory category;

	private final String title;

	private final String body;

	/** 이동할 대상. 없으면 목록에만 표시 */
	private final @Nullable NotificationTarget target;

	private final boolean read;

	private final LocalDateTime createdAt;

	/** 다음 페이지 커서(이 알림 바로 뒤부터) */
	public NotificationCursor cursor() {
		return NotificationCursor.of(createdAt, id);
	}
}
