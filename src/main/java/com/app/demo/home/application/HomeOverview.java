package com.app.demo.home.application;

import com.app.demo.home.domain.HomeSummary;
import com.app.demo.notice.domain.Notice;
import org.jspecify.annotations.Nullable;

/**
 * 홈 화면 한 장에 필요한 값.
 *
 * @param summary      요약 수치
 * @param latestNotice 최근 공지 1건. 없으면 null(응답에서 latestNotice 제외)
 */
public record HomeOverview(HomeSummary summary, @Nullable Notice latestNotice) {
}
