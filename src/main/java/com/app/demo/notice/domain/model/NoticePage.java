package com.app.demo.notice.domain.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** 공지 목록 한 페이지. hasNext 이면 nextCursor 로 이어 받는다 */
public record NoticePage(List<Notice> items, boolean hasNext, @Nullable NoticeCursor nextCursor) {
}
