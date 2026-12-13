package com.korpay.merchant.notification.api.dto;

import com.korpay.merchant.notification.domain.model.Notification;
import com.korpay.merchant.notification.domain.model.NotificationCursor;
import com.korpay.merchant.notification.domain.model.NotificationPage;
import com.korpay.merchant.notification.domain.model.NotificationTarget;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** GET /api/notifications 응답. 최신순, 마지막 페이지면 hasNext=false 이고 nextCursor 는 생략 */
@JsonPropertyOrder({"items", "nextCursor", "hasNext"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationListResponse {

	private final List<Item> items;

	private final @Nullable String nextCursor;

	private final boolean hasNext;

	public static NotificationListResponse from(NotificationPage page) {
		NotificationCursor next = page.getNextCursor();
		return NotificationListResponse.with()
				.items(page.getItems().stream().map(Item::from).toList())
				.nextCursor(next == null ? null : next.encode())
				.hasNext(page.hasNext())
				.create();
	}

	/** target 이 없으면 응답에서 제외 */
	@JsonPropertyOrder({"id", "category", "title", "body", "createdAt", "read", "target"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Item {

		private final String id;

		private final String category;

		private final String title;

		private final String body;

		private final LocalDateTime createdAt;

		private final boolean read;

		private final @Nullable Target target;

		static Item from(Notification n) {
			NotificationTarget target = n.getTarget();
			return Item.with()
					.id(String.valueOf(n.getId()))
					.category(n.getCategory().getKey())
					.title(n.getTitle())
					.body(n.getBody())
					.createdAt(n.getCreatedAt())
					.read(n.isRead())
					.target(target == null ? null : Target.from(target))
					.create();
		}
	}

	@JsonPropertyOrder({"type", "id"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Target {

		private final String type;

		private final String id;

		static Target from(NotificationTarget t) {
			return Target.with()
					.type(t.getType().getKey())
					.id(t.getId())
					.create();
		}
	}
}
