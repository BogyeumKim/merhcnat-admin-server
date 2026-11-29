package com.app.demo.merchant.api;

import com.app.demo.global.config.SupportProperties;
import com.app.demo.global.security.AuthUser;
import com.app.demo.merchant.api.dto.MerchantDetailResponse;
import com.app.demo.merchant.api.dto.MerchantFeaturesResponse;
import com.app.demo.merchant.api.dto.MerchantListResponse;
import com.app.demo.merchant.api.dto.MerchantSearchRequest;
import com.app.demo.merchant.api.dto.MerchantSummaryResponse;
import com.app.demo.merchant.application.MerchantListResult;
import com.app.demo.merchant.application.MerchantService;
import com.app.demo.merchant.application.MerchantView;
import com.app.demo.merchant.domain.MerchantSearch;
import com.app.demo.merchant.domain.MerchantSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 가맹점 기능 상태 API (Bearer Access-Token 필요). 조회는 모두 로그인 사용자의 범위 안에서만 한다 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class MerchantController {

	/** merchant_id 형식(varchar(10)): 영문·숫자·_·- 1~10자 */
	private static final String MERCHANT_ID_PATTERN = "[A-Za-z0-9_-]{1,10}";

	private final MerchantService merchantService;
	private final SupportProperties support;

	/** 가맹점(MID) 계정: 내 가맹점의 기능 상태 */
	@PreAuthorize("hasRole('MID')")
	@GetMapping("/api/merchants/me/features")
	public MerchantFeaturesResponse myFeatures(@AuthenticationPrincipal AuthUser user) {
		log.info("Merchant my features received");

		MerchantView view = merchantService.myMerchant(user.getUserId());

		return MerchantFeaturesResponse.from(view, support);
	}

	/** 그룹·대리점 계정: 범위 안 가맹점의 기능별 합계 */
	@PreAuthorize("hasAnyRole('CO_NO', 'GID', 'L3_VID', 'L2_VID', 'L1_VID', 'VGRP')")
	@GetMapping("/api/merchants/features/summary")
	public MerchantSummaryResponse summary(@AuthenticationPrincipal AuthUser user) {
		log.info("Merchant feature summary received");

		MerchantSummary summary = merchantService.summary(user.getUserId());

		return MerchantSummaryResponse.from(summary, support);
	}

	/** 가맹점 상세(모든 업무 역할, 범위 안만). 형식이 틀린 MID 는 400 BAD_REQUEST, 범위 밖·없는 MID 는 400 MERCHANT_NOT_FOUND */
	@GetMapping("/api/merchants/{merchantId}")
	public MerchantDetailResponse detail(@AuthenticationPrincipal AuthUser user,
			@PathVariable @Pattern(regexp = MERCHANT_ID_PATTERN) String merchantId) {
		log.info("Merchant detail received");

		MerchantView view = merchantService.detail(user.getUserId(), merchantId);

		return MerchantDetailResponse.from(view);
	}

	/** 그룹·대리점 계정: 범위 안 가맹점 목록(검색·상태·기능 상태 필터, 페이지) */
	@PreAuthorize("hasAnyRole('CO_NO', 'GID', 'L3_VID', 'L2_VID', 'L1_VID', 'VGRP')")
	@GetMapping("/api/merchants")
	public MerchantListResponse list(@AuthenticationPrincipal AuthUser user, @Valid @ModelAttribute MerchantSearchRequest request) {
		log.info("Merchant list received");

		MerchantSearch search = request.toCommand();
		MerchantListResult result = merchantService.search(user.getUserId(), search);

		return MerchantListResponse.from(result);
	}
}
