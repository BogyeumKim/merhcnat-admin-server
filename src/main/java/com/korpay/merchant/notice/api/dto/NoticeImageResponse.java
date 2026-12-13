package com.korpay.merchant.notice.api.dto;

import com.korpay.merchant.notice.domain.model.NoticeImage;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 공지 사진(팝업·상세 공통). alt 가 없으면 응답에서 제외 */
@JsonPropertyOrder({"url", "width", "height", "alt"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticeImageResponse {

	private final String url;

	private final int width;

	private final int height;

	private final @Nullable String alt;

	static @Nullable NoticeImageResponse from(@Nullable NoticeImage image) {
		if (image == null) {
			return null;
		}
		return NoticeImageResponse.with()
				.url(image.getUrl())
				.width(image.getWidth())
				.height(image.getHeight())
				.alt(image.getAlt())
				.create();
	}
}
