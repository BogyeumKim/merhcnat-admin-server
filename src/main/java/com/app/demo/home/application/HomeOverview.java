package com.app.demo.home.application;

import com.app.demo.home.domain.model.HomeSummary;
import com.app.demo.notice.domain.model.Notice;
import org.jspecify.annotations.Nullable;

/**
 * 홈 화면 한 장에 필요한 값.
 *
 * @param summary      요약 수치
 * @param latestNotice      최근 일반 공지 1건. 없으면 null(응답에서 제외)
 * @param installmentNotice 최근 카드사 무이자 할부 안내 1건. 없으면 null(응답에서 제외)
 */
public record HomeOverview(HomeSummary summary, @Nullable Notice latestNotice, @Nullable Notice installmentNotice) {
}
