package com.korpay.merchant.notice.api.dto;

import com.korpay.merchant.notice.domain.model.Notice;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** GET /api/notices/popup 응답 본문(200). 공지가 없으면 notices 는 빈 배열. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticePopupResponse {

	private final List<Item> notices;

	public static NoticePopupResponse from(List<Notice> notices) {
		List<Item> items = notices.stream().map(Item::from).toList();
		return NoticePopupResponse.with()
				.notices(items)
				.create();
	}

	/** image 가 없으면 응답에서 제외, 사진 한 장 공지는 body 가 빈 문자열 */
	@JsonPropertyOrder({"id", "category", "title", "body", "image"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Item {

		private final String id;

		/** general | installment */
		private final String category;

		private final String title;

		private final String body;

		private final @Nullable NoticeImageResponse image;

		static Item from(Notice n) {
			return Item.with()
					.id(n.getId())
					.category(n.getCategory().getKey())
					.title(n.getTitle())
					.body(n.getBody())
					.image(NoticeImageResponse.from(n.getImage()))
					.create();
		}
	}
}
