package com.app.demo.home.application;

import com.app.demo.home.domain.model.HomeSummary;
import com.app.demo.home.infrastructure.HomeSummaryProvider;
import com.app.demo.notice.application.NoticeService;
import com.app.demo.notice.domain.model.Notice;
import com.app.demo.notice.domain.model.NoticeCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 홈 화면 요약 유스케이스: 요약 값 + 종류별 최근 공지 1건씩(일반·카드사 무이자) */
@Service
@RequiredArgsConstructor
public class HomeService {

	private final HomeSummaryProvider summaries;
	private final NoticeService noticeService;

	public HomeOverview overview(String userId) {
		HomeSummary summary = summaries.summaryOf(userId);
		Notice latestNotice = noticeService.latestNotice(NoticeCategory.GENERAL).orElse(null);
		Notice installmentNotice = noticeService.latestNotice(NoticeCategory.INSTALLMENT).orElse(null);
		return HomeOverview.with()
				.summary(summary)
				.latestNotice(latestNotice)
				.installmentNotice(installmentNotice)
				.create();
	}
}
