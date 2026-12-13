package com.korpay.merchant.merchant.infrastructure.persistence;

import com.korpay.merchant.merchant.domain.model.FeatureRules;
import com.korpay.merchant.merchant.domain.model.FeatureState;
import com.korpay.merchant.merchant.domain.model.FeatureStateCounts;
import com.korpay.merchant.merchant.domain.model.Merchant;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.merchant.domain.model.MerchantPage;
import com.korpay.merchant.merchant.domain.model.MerchantScope;
import com.korpay.merchant.merchant.domain.model.MerchantSearch;
import com.korpay.merchant.merchant.domain.model.MerchantStatus;
import com.korpay.merchant.merchant.domain.model.MerchantSummary;
import com.korpay.merchant.merchant.domain.repository.MerchantRepository;
import com.korpay.merchant.merchant.infrastructure.persistence.entity.MerchantEntity;
import com.korpay.merchant.merchant.infrastructure.persistence.mapper.MerchantMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 가맹점 저장소(MyBatis-Plus). 범위 조건은 {@link #applyScope} 한 곳에서만 만든다. */
@Repository
@RequiredArgsConstructor
class MerchantRepositoryImpl implements MerchantRepository {

	private static final String TOTAL_COLUMN = "total_count";
	private static final String ACTIVE_COLUMN = "active_count";

	private final MerchantMapper mapper;

	@Override
	public Optional<Merchant> findInScope(MerchantScope scope, String merchantId) {
		LambdaQueryWrapper<MerchantEntity> query = inScope(scope).eq(MerchantEntity::getMerchantId, merchantId);
		return Optional.ofNullable(mapper.selectOne(query)).map(MerchantRepositoryImpl::toDomain);
	}

	/**
	 * 합계: 범위 안 가맹점을 한 번 훑어 기능×상태마다 SUM(CASE WHEN …)으로 센다(행은 가져오지 않음).
	 * 상태 조건은 겹치지 않고 빠짐없이 나뉘어 기능마다 네 값의 합 = 전체 수.
	 */
	@Override
	public MerchantSummary summarize(MerchantScope scope, FeatureRules rules) {
		List<String> columns = new ArrayList<>();
		columns.add("COUNT(*) AS " + TOTAL_COLUMN);
		columns.add(sumWhen(MerchantFeatureSql.ACTIVE) + " AS " + ACTIVE_COLUMN);
		for (MerchantFeature feature : MerchantFeature.values()) {
			for (FeatureState state : FeatureState.values()) {
				columns.add(sumWhen(MerchantFeatureSql.condition(feature, state, rules)) + " AS " + alias(feature, state));
			}
		}
		QueryWrapper<MerchantEntity> query = Wrappers.query();
		query.select(columns.toArray(String[]::new));
		applyScope(query.lambda(), scope);
		Map<String, Object> row = mapper.selectMaps(query).stream().findFirst().orElse(Map.of());

		Map<MerchantFeature, FeatureStateCounts> features = new EnumMap<>(MerchantFeature.class);
		for (MerchantFeature feature : MerchantFeature.values()) {
			features.put(feature, FeatureStateCounts.with()
					.available(number(row, alias(feature, FeatureState.AVAILABLE)))
					.unavailable(number(row, alias(feature, FeatureState.UNAVAILABLE)))
					.suspended(number(row, alias(feature, FeatureState.SUSPENDED)))
					.notApplicable(number(row, alias(feature, FeatureState.NOT_APPLICABLE)))
					.create());
		}
		return MerchantSummary.of(number(row, TOTAL_COLUMN), number(row, ACTIVE_COLUMN), features);
	}

	@Override
	public MerchantPage search(MerchantScope scope, MerchantSearch search, FeatureRules rules) {
		LambdaQueryWrapper<MerchantEntity> filter = filtered(scope, search, rules);
		long total = mapper.selectCount(filter);
		if (total == 0) {
			return MerchantPage.of(List.of(), 0);
		}
		// page·size 는 요청 검증(상한)을 거친 정수라 그대로 붙여도 안전하다
		LambdaQueryWrapper<MerchantEntity> pageQuery = filtered(scope, search, rules)
				.orderByAsc(MerchantEntity::getMerchantId)
				.last("LIMIT " + search.getSize() + " OFFSET " + search.offset());
		List<Merchant> items = mapper.selectList(pageQuery).stream().map(MerchantRepositoryImpl::toDomain).toList();
		return MerchantPage.of(items, total);
	}

	/** 범위 + 검색 조건 */
	private static LambdaQueryWrapper<MerchantEntity> filtered(MerchantScope scope, MerchantSearch search, FeatureRules rules) {
		LambdaQueryWrapper<MerchantEntity> query = inScope(scope);
		String keyword = search.getKeyword();
		if (keyword != null) {
			String escaped = escapeLike(keyword);
			query.and(w -> w.likeRight(MerchantEntity::getMerchantId, escaped).or().like(MerchantEntity::getMerchantName, escaped));
		}
		MerchantStatus status = search.getStatus();
		if (status != null) {
			query.apply(status == MerchantStatus.ACTIVE ? MerchantFeatureSql.ACTIVE : MerchantFeatureSql.SUSPENDED);
		}
		MerchantFeature feature = search.getFeature();
		FeatureState state = search.getFeatureState();
		if (feature != null && state != null) {
			query.apply(MerchantFeatureSql.condition(feature, state, rules));
		}
		return query;
	}

	private static LambdaQueryWrapper<MerchantEntity> inScope(MerchantScope scope) {
		LambdaQueryWrapper<MerchantEntity> query = Wrappers.lambdaQuery(MerchantEntity.class);
		applyScope(query, scope);
		return query;
	}

	/** 역할별 범위 조건(MerchantScope 표와 같다). 범위 ID 는 바인딩 값으로만 들어간다 */
	private static void applyScope(LambdaQueryWrapper<MerchantEntity> query, MerchantScope scope) {
		String id = scope.getScopeId();
		switch (scope.getRole()) {
			case CO_NO -> query.eq(MerchantEntity::getCompanyNumber, id);
			case MID -> query.eq(MerchantEntity::getMerchantId, id);
			case GID -> query.eq(MerchantEntity::getGid, id);
			case L3_VID -> query.eq(MerchantEntity::getL3Vid, id);
			case L2_VID -> query.eq(MerchantEntity::getL2Vid, id);
			case L1_VID -> query.eq(MerchantEntity::getL1Vid, id);
			case VGRP -> query.apply("l1_vid IN (SELECT vid FROM group_vid WHERE group_id = {0})", id);
		}
	}

	/** LIKE 의 와일드카드(%, _)와 이스케이프 문자(\)를 글자 그대로 찾게 한다 */
	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static String sumWhen(String condition) {
		return "COALESCE(SUM(CASE WHEN " + condition + " THEN 1 ELSE 0 END), 0)";
	}

	/** 집계 열 이름(ex. sms_request__not_applicable) */
	private static String alias(MerchantFeature feature, FeatureState state) {
		return (feature.name() + "__" + state.name()).toLowerCase(Locale.ROOT);
	}

	/** 집계 결과(드라이버에 따라 Long·BigDecimal) → long. 범위가 비면 COUNT 0, 합계는 COALESCE 로 0 */
	private static long number(Map<String, Object> row, String alias) {
		Object value = row.get(alias);
		return value instanceof Number number ? number.longValue() : 0;
	}

	private static Merchant toDomain(MerchantEntity e) {
		return Merchant.with()
				.merchantId(e.getMerchantId())
				.merchantName(e.getMerchantName())
				.gid(e.getGid())
				.l1Vid(e.getL1Vid())
				.l2Vid(e.getL2Vid())
				.l3Vid(e.getL3Vid())
				.paymentType(e.getPaymentType())
				.useFlg(e.getUseFlg())
				.smsFlg(e.getSmsFlg())
				.keyinFlg(e.getKeyinFlg())
				.create();
	}
}
