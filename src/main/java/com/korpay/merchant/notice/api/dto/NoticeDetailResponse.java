package com.korpay.merchant.notice.api.dto;

import com.korpay.merchant.notice.domain.model.Notice;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** GET /api/notices/{id} 응답. image 가 없으면 생략, 사진 한 장 공지는 body 가 빈 문자열 */
@JsonPropertyOrder({"id", "category", "title", "body", "image", "date"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticeDetailResponse {

	private final String id;

	/** general | installment */
	private final String category;

	private final String title;

	private final String body;

	private final @Nullable NoticeImageResponse image;

	/** 등록일 yyyy-MM-dd */
	private final String date;

	public static NoticeDetailResponse from(Notice n) {
		return NoticeDetailResponse.with()
				.id(n.getId())
				.category(n.getCategory().getKey())
				.title(n.getTitle())
				.body(n.getBody())
				.image(NoticeImageResponse.from(n.getImage()))
				.date(n.createdOn().toString())
				.create();
	}
}
