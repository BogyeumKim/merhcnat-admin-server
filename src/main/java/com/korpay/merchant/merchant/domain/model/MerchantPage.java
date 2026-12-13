package com.korpay.merchant.merchant.domain.model;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 가맹점 목록 한 페이지 + 조건에 맞는 전체 건수 */
@Getter
@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
public class MerchantPage {

	private final List<Merchant> items;

	private final long totalCount;
}
