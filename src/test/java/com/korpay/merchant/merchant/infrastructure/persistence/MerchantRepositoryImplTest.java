package com.korpay.merchant.merchant.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.korpay.merchant.merchant.domain.model.PaymentType;
import com.korpay.merchant.merchant.domain.policy.MerchantFeaturePolicy;
import com.korpay.merchant.merchant.domain.repository.MerchantRepository;
import com.korpay.merchant.merchant.infrastructure.persistence.entity.MerchantEntity;
import com.korpay.merchant.merchant.infrastructure.persistence.mapper.MerchantMapper;
import com.korpay.merchant.support.security.UserRole;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 로컬 DB 에 임시 가맹점(결제 유형 × 플래그 × 정지 전 조합)을 넣고, SQL 집계·필터가 정책(MerchantFeaturePolicy)과 같은 결과인지,
 * 역할별 범위 조건이 맞는지 확인한다(끝나면 삭제). merchant_id 는 ZT 로 시작한다.
 */
@ActiveProfiles("local")
@SpringBootTest
class MerchantRepositoryImplTest {

	private static final String PREFIX = "ZT";
	private static final String L1 = "ZTL1";
	private static final String OTHER_L1 = "ZTL1X";
	private static final String GROUP = "ZTGRP";
	private static final FeatureRules RULES = FeatureRules.of(EnumSet.of(PaymentType.KEYIN), EnumSet.of(PaymentType.ONLINE_AUTH));
	private static final Integer[] TYPES = {1, 2, 3, 4, 6, 5, null};
	private static final Integer[] FLAGS = {0, 1, null};

	@Autowired
	MerchantRepository merchants;

	@Autowired
	MerchantMapper mapper;

	@Autowired
	JdbcTemplate jdbc;

	/** 범위 L1 = ZTL1 에 넣은 전 조합 가맹점 */
	private final List<Merchant> inserted = new ArrayList<>();

	@BeforeEach
	void setUp() {
		cleanUp();
		int seq = 0;
		for (Integer type : TYPES) {
			for (Integer sms : FLAGS) {
				for (Integer keyin : FLAGS) {
					for (Integer use : FLAGS) {
						seq++;
						String gid = seq % 2 == 0 ? "ZTG1" : "ZTG2";
						String l2 = seq % 3 == 0 ? "ZTL2" : null;
						String l3 = seq % 5 == 0 ? "ZTL3" : null;
						String cono = seq % 4 == 0 ? "ZT00000001" : "ZT00000002";
						insert(id(seq), "테스트가맹점_" + seq, gid, L1, l2, l3, cono, type, sms, keyin, use);
						inserted.add(merchant(id(seq), "테스트가맹점_" + seq, gid, L1, l2, l3, type, use, sms, keyin));
					}
				}
			}
		}
		// 범위 밖 가맹점(다른 L1) 하나 + VGRP 매핑(ZTGRP → ZTL1)
		insert("ZTX0000001", "범위밖가맹점", "ZTG9", OTHER_L1, null, null, "ZT00000009", 3, 0, 0, 0);
		jdbc.update("INSERT INTO group_vid (group_id, vid) VALUES (?, ?)", GROUP, L1);
	}

	@AfterEach
	void cleanUp() {
		mapper.delete(Wrappers.lambdaQuery(MerchantEntity.class).likeRight(MerchantEntity::getMerchantId, PREFIX));
		jdbc.update("DELETE FROM group_vid WHERE group_id = ?", GROUP);
		inserted.clear();
	}

	@Test
	@DisplayName("기능×상태 SQL 필터 결과가 정책 판단과 같다(전 조합)")
	void sqlFilterMatchesPolicy() {
		MerchantScope scope = MerchantScope.of(UserRole.L1_VID, L1);
		for (MerchantFeature feature : MerchantFeature.values()) {
			for (FeatureState state : FeatureState.values()) {
				MerchantPage page = merchants.search(scope, searchOf(null, null, feature, state, 0, 1000), RULES);
				Set<String> expected = inserted.stream()
						.filter(m -> MerchantFeaturePolicy.stateOf(m, feature, RULES) == state)
						.map(Merchant::getMerchantId).collect(Collectors.toSet());
				assertThat(ids(page)).as("%s=%s", feature, state).isEqualTo(expected);
				assertThat(page.getTotalCount()).isEqualTo(expected.size());
			}
		}
	}

	@Test
	@DisplayName("합계(조건부 SUM 한 번)의 기능별 상태별 수가 정책으로 센 값과 같고, 네 값의 합은 전체 수와 같다")
	void summaryMatchesPolicy() {
		MerchantSummary summary = merchants.summarize(MerchantScope.of(UserRole.L1_VID, L1), RULES);

		assertThat(summary.getTotalCount()).isEqualTo(inserted.size());
		assertThat(summary.getActiveCount()).isEqualTo(inserted.stream().filter(m -> m.status() == MerchantStatus.ACTIVE).count());
		for (MerchantFeature feature : MerchantFeature.values()) {
			FeatureStateCounts expected = FeatureStateCounts.with()
					.available(countByPolicy(feature, FeatureState.AVAILABLE))
					.unavailable(countByPolicy(feature, FeatureState.UNAVAILABLE))
					.suspended(countByPolicy(feature, FeatureState.SUSPENDED))
					.notApplicable(countByPolicy(feature, FeatureState.NOT_APPLICABLE))
					.create();
			FeatureStateCounts actual = summary.getFeatures().get(feature);
			assertThat(actual).as(feature.getKey()).isEqualTo(expected);
			assertThat(actual.total()).as(feature.getKey()).isEqualTo(summary.getTotalCount());
		}
	}

	private long countByPolicy(MerchantFeature feature, FeatureState state) {
		return inserted.stream().filter(m -> MerchantFeaturePolicy.stateOf(m, feature, RULES) == state).count();
	}

	@Test
	@DisplayName("역할별 범위 조건: CO_NO·MID·GID·L3·L2·L1·VGRP, 범위 밖 가맹점은 보이지 않는다")
	void scopeByRole() {
		assertThat(count(MerchantScope.of(UserRole.CO_NO, "ZT00000001"))).isEqualTo(inserted.stream().filter(m -> seqOf(m) % 4 == 0).count());
		assertThat(count(MerchantScope.of(UserRole.MID, id(1)))).isEqualTo(1);
		assertThat(count(MerchantScope.of(UserRole.GID, "ZTG1"))).isEqualTo(inserted.stream().filter(m -> "ZTG1".equals(m.getGid())).count());
		assertThat(count(MerchantScope.of(UserRole.L3_VID, "ZTL3"))).isEqualTo(inserted.stream().filter(m -> "ZTL3".equals(m.getL3Vid())).count());
		assertThat(count(MerchantScope.of(UserRole.L2_VID, "ZTL2"))).isEqualTo(inserted.stream().filter(m -> "ZTL2".equals(m.getL2Vid())).count());
		assertThat(count(MerchantScope.of(UserRole.L1_VID, L1))).isEqualTo(inserted.size());
		assertThat(count(MerchantScope.of(UserRole.VGRP, GROUP))).isEqualTo(inserted.size()); // 범위 밖(ZTL1X) 제외
		assertThat(count(MerchantScope.of(UserRole.VGRP, "ZTNOGRP"))).isZero();

		assertThat(merchants.findInScope(MerchantScope.of(UserRole.L1_VID, L1), "ZTX0000001")).isEmpty();
		assertThat(merchants.findInScope(MerchantScope.of(UserRole.L1_VID, OTHER_L1), "ZTX0000001")).isPresent();
	}

	@Test
	@DisplayName("목록: merchant_id 순 페이지, 상태 필터, 키워드(MID 앞부분·상호 일부, % _ 는 글자 그대로)")
	void pagingStatusKeyword() {
		MerchantScope scope = MerchantScope.of(UserRole.L1_VID, L1);
		MerchantPage first = merchants.search(scope, searchOf(null, null, null, null, 0, 10), RULES);
		MerchantPage second = merchants.search(scope, searchOf(null, null, null, null, 1, 10), RULES);
		assertThat(first.getItems()).extracting(Merchant::getMerchantId).containsExactly(
				inserted.stream().map(Merchant::getMerchantId).sorted().limit(10).toArray(String[]::new));
		assertThat(second.getItems().get(0).getMerchantId()).isEqualTo(id(11));
		assertThat(first.getTotalCount()).isEqualTo(inserted.size());

		long suspended = inserted.stream().filter(m -> m.status() == MerchantStatus.SUSPENDED).count();
		assertThat(merchants.search(scope, searchOf(null, MerchantStatus.SUSPENDED, null, null, 0, 1), RULES).getTotalCount())
				.isEqualTo(suspended);

		assertThat(ids(merchants.search(scope, searchOf(id(7), null, null, null, 0, 50), RULES))).containsExactly(id(7));
		assertThat(merchants.search(scope, searchOf("가맹점_12", null, null, null, 0, 50), RULES).getTotalCount())
				.isEqualTo(inserted.stream().filter(m -> String.valueOf(m.getMerchantName()).contains("가맹점_12")).count());
		assertThat(merchants.search(scope, searchOf("%", null, null, null, 0, 50), RULES).getTotalCount()).isZero();
		assertThat(merchants.search(scope, searchOf("_", null, null, null, 0, 50), RULES).getTotalCount())
				.isEqualTo(inserted.size()); // 상호에 '_' 가 글자로 들어 있다
	}

	private long count(MerchantScope scope) {
		return merchants.search(scope, searchOf(null, null, null, null, 0, 1), RULES).getTotalCount();
	}

	private static Set<String> ids(MerchantPage page) {
		return page.getItems().stream().map(Merchant::getMerchantId).collect(Collectors.toSet());
	}

	private static String id(int seq) {
		return PREFIX + "%08d".formatted(seq);
	}

	private static int seqOf(Merchant merchant) {
		return Integer.parseInt(merchant.getMerchantId().substring(PREFIX.length()));
	}

	private void insert(String id, String name, String gid, String l1, @Nullable String l2, @Nullable String l3, String cono,
			@Nullable Integer type, @Nullable Integer sms, @Nullable Integer keyin, @Nullable Integer use) {
		jdbc.update("INSERT INTO merchant (merchant_id, merchant_name, gid, vid, l1_vid, l2_vid, l3_vid, company_number, sms_flg, keyin_flg,"
				+ " use_flg, payment_type) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				id, name, gid, l1, l1, l2, l3, cono, sms, keyin, use, type);
	}

	private static Merchant merchant(String merchantId, @Nullable String merchantName, @Nullable String gid, @Nullable String l1Vid,
			@Nullable String l2Vid, @Nullable String l3Vid, @Nullable Integer paymentType, @Nullable Integer useFlg, @Nullable Integer smsFlg,
			@Nullable Integer keyinFlg) {
		return Merchant.with()
				.merchantId(merchantId)
				.merchantName(merchantName)
				.gid(gid)
				.l1Vid(l1Vid)
				.l2Vid(l2Vid)
				.l3Vid(l3Vid)
				.paymentType(paymentType)
				.useFlg(useFlg)
				.smsFlg(smsFlg)
				.keyinFlg(keyinFlg)
				.create();
	}

	private static MerchantSearch searchOf(@Nullable String keyword, @Nullable MerchantStatus status, @Nullable MerchantFeature feature,
			@Nullable FeatureState featureState, int page, int size) {
		return MerchantSearch.with()
				.keyword(keyword)
				.status(status)
				.feature(feature)
				.featureState(featureState)
				.page(page)
				.size(size)
				.create();
	}
}
