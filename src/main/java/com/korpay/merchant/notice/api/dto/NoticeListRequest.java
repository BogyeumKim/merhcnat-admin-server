package com.korpay.merchant.notice.api.dto;

import com.korpay.merchant.notice.application.NoticeListQuery;
import com.korpay.merchant.notice.domain.model.NoticeCategory;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 공지 목록 조회(쿼리 파라미터). cursor 는 직전 응답의 nextCursor 를 그대로 보낸다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticeListRequest {

	static final int DEFAULT_SIZE = 20;
	static final int MAX_SIZE = 50;

	@Pattern(regexp = "general|installment")
	private final @Nullable String category;

	@Size(max = 100)
	private final @Nullable String cursor;

	@Min(1)
	@Max(MAX_SIZE)
	private final @Nullable Integer size;

	/** 깨진 cursor 는 여기서 400 INVALID_INPUT */
	public NoticeListQuery toCommand() {
		return NoticeListQuery.with()
				.category(category == null ? null : NoticeCategory.fromKey(category).orElse(null))
				.cursor(cursor == null || cursor.isEmpty() ? null : NoticeCursor.decode(cursor))
				.size(size == null ? DEFAULT_SIZE : size)
				.create();
	}
}
