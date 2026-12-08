package com.app.demo.merchant.domain.model;

import java.util.List;

/** 가맹점 목록 한 페이지 + 조건에 맞는 전체 건수 */
public record MerchantPage(List<Merchant> items, long totalCount) {
}
