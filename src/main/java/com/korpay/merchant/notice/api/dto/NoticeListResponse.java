package com.korpay.merchant.notice.api.dto;

import com.korpay.merchant.notice.domain.model.Notice;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import com.korpay.merchant.notice.domain.model.NoticePage;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** GET /api/notices 응답. 최신순, 마지막 페이지면 hasNext=false 이고 nextCursor 는 생략 */
@JsonPropertyOrder({"items", "nextCursor", "hasNext"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticeListResponse {

	private final List<Item> items;

	private final @Nullable String nextCursor;

	private final boolean hasNext;

	public static NoticeListResponse from(NoticePage page) {
		NoticeCursor next = page.getNextCursor();
		return NoticeListResponse.with()
				.items(page.getItems().stream().map(Item::from).toList())
				.nextCursor(next == null ? null : next.encode())
				.hasNext(page.hasNext())
				.create();
	}

	/** 목록 한 줄(본문·사진은 상세에서) */
	@JsonPropertyOrder({"id", "category", "title", "date"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Item {

		private final String id;

		private final String category;

		private final String title;

		/** 등록일 yyyy-MM-dd */
		private final String date;

		static Item from(Notice n) {
			return Item.with()
					.id(n.getId())
					.category(n.getCategory().getKey())
					.title(n.getTitle())
					.date(n.createdOn().toString())
					.create();
		}
	}
}
