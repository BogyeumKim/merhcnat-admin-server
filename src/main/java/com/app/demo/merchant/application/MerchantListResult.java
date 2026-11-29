package com.app.demo.merchant.application;

import java.util.List;

/** 가맹점 목록 한 페이지 */
public record MerchantListResult(List<MerchantView> items, int page, int size, long totalCount) {
}
