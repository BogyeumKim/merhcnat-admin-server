package com.korpay.merchant.home.application;

import com.korpay.merchant.home.domain.model.HomeSummary;
import com.korpay.merchant.notice.domain.model.Notice;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 홈 화면 한 장에 필요한 값. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class HomeOverview {

	/** 요약 수치 */
	private final HomeSummary summary;

	/** 최근 일반 공지 1건. 없으면 null(응답에서 제외) */
	private final @Nullable Notice latestNotice;

	/** 최근 카드사 무이자 할부 안내 1건. 없으면 null(응답에서 제외) */
	private final @Nullable Notice installmentNotice;
}
