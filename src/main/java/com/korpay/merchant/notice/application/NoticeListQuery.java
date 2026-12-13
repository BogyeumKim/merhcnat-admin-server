package com.korpay.merchant.notice.application;

import com.korpay.merchant.notice.domain.model.NoticeCategory;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 공지 목록 조회 조건. category·cursor 가 null 이면 전체·첫 페이지 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticeListQuery {

	private final @Nullable NoticeCategory category;

	private final @Nullable NoticeCursor cursor;

	private final int size;
}
