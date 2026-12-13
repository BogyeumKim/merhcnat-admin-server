package com.korpay.merchant.merchant.api.dto;

import com.korpay.merchant.merchant.application.MerchantListResult;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 가맹점 목록(merchant_id 순). page 는 0 부터, totalCount 는 조건에 맞는 전체 건수 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MerchantListResponse {

	private final List<MerchantItemResponse> items;

	private final int page;

	private final int size;

	private final long totalCount;

	public static MerchantListResponse from(MerchantListResult result) {
		return MerchantListResponse.with()
				.items(result.getItems().stream().map(MerchantItemResponse::from).toList())
				.page(result.getPage())
				.size(result.getSize())
				.totalCount(result.getTotalCount())
				.create();
	}
}
