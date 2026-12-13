package com.korpay.merchant.notice.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 공지 종류. key 는 API 값이자 DB(notice.category) 값이다. 앱 홈은 종류마다 최신 1건을 보여 준다. */
@Getter
@RequiredArgsConstructor
public enum NoticeCategory {
	/** 일반 공지(홈의 "최근 공지") */
	GENERAL("general"),
	/** 카드사 무이자 할부 안내(홈의 "카드사 무이자") */
	INSTALLMENT("installment");

	private final String key;

	public static Optional<NoticeCategory> fromKey(String key) {
		return Arrays.stream(values()).filter(category -> category.key.equals(key)).findFirst();
	}
}
