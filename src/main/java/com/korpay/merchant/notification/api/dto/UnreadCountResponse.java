package com.korpay.merchant.notification.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** GET /api/notifications/unread-count 응답. 정확한 수를 주고 "99+" 같은 표시는 앱이 정한다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UnreadCountResponse {

	private final long unreadCount;

	public static UnreadCountResponse from(long unreadCount) {
		return UnreadCountResponse.with().unreadCount(unreadCount).create();
	}
}
