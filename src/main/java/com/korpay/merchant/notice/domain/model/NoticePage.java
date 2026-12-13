package com.korpay.merchant.notice.domain.model;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 공지 목록 한 페이지. hasNext 이면 nextCursor 로 이어 받는다 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NoticePage {

	private final List<Notice> items;

	@Getter(AccessLevel.NONE)
	private final boolean hasNext;

	private final @Nullable NoticeCursor nextCursor;

	public static NoticePage of(List<Notice> items, boolean hasNext, @Nullable NoticeCursor nextCursor) {
		return new NoticePage(List.copyOf(items), hasNext, nextCursor);
	}

	public boolean hasNext() {
		return hasNext;
	}
}
