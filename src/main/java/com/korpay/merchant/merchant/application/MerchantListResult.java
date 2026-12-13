package com.korpay.merchant.merchant.application;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 가맹점 목록 한 페이지 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantListResult {

	private final List<MerchantView> items;

	private final int page;

	private final int size;

	private final long totalCount;
}
