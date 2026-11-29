package com.app.demo.merchant.api;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.Session;
import com.app.demo.auth.domain.SessionStore;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.global.security.UserRole;
import com.app.demo.user.infrastructure.persistence.UserEntity;
import com.app.demo.user.infrastructure.persistence.UserMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 가맹점 기능 상태 API: 역할별 접근(MID 전용 / 그룹 전용), 응답 형태, 범위 없음, 입력 검증.
 * 로컬 DB 에 임시 사용자(zz_merchant_api_*)와 가맹점(ZA*)을 만들고 끝나면 지운다.
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
class MerchantApiTest {

	private static final String MID_USER = "zz_merchant_api_mid";
	private static final String L1_USER = "zz_merchant_api_l1";
	private static final String NO_SCOPE_USER = "zz_merchant_api_none";
	private static final String L1 = "ZAL1";

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	@Autowired
	UserMapper users;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		cleanUp();
		insertMerchant("ZA00000001", 3, 0, 1, 0);  // 키인결제: SMS available, 키인 unavailable
		insertMerchant("ZA00000002", 1, 0, 0, 0);  // 단말기: 요청 기능 notApplicable
		insertMerchant("ZA00000003", 6, 0, 0, 1);  // 간편결제, 정지
		jdbc.update("INSERT INTO merchant (merchant_id, merchant_name, l1_vid, use_flg, payment_type) VALUES ('ZA00000009', '범위밖', 'ZAL1X', 0, 3)");
		insertUser(MID_USER, UserRole.MID, "ZA00000001", null);
		insertUser(L1_USER, UserRole.L1_VID, null, L1);
		insertUser(NO_SCOPE_USER, UserRole.L1_VID, null, null);
	}

	@AfterEach
	void cleanUp() {
		for (String user : List.of(MID_USER, L1_USER, NO_SCOPE_USER)) {
			users.deleteById(user);
			sessions.delete(user);
		}
		jdbc.update("DELETE FROM merchant WHERE merchant_id LIKE 'ZA%'");
	}

	@Test
	@DisplayName("MID 계정: 내 가맹점 기능 상태(사업자번호 없음)")
	void myFeatures() throws Exception {
		mvc.perform(auth(get("/api/merchants/me/features"), MID_USER, UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.merchantId").value("ZA00000001"))
				.andExpect(jsonPath("$.merchantName").value("테스트ZA00000001"))
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.paymentType").value(3))
				.andExpect(jsonPath("$.features.smsRequest").value("available"))
				.andExpect(jsonPath("$.features.kakaoRequest").value("notApplicable"))
				.andExpect(jsonPath("$.features.keyinRequest").value("unavailable"))
				.andExpect(jsonPath("$.features.cashReceipt").value("notApplicable"))
				.andExpect(jsonPath("$.features.cancelRequest").value("available"))
				.andExpect(jsonPath("$.support.kakaoChannelUrl").value(startsWith("https://pf.kakao.com/")))
				.andExpect(jsonPath("$.companyNumber").doesNotExist());
	}

	@Test
	@DisplayName("역할별 접근: 그룹 계정의 me/features, MID 계정의 summary·목록은 403 FORBIDDEN")
	void roleAccess() throws Exception {
		mvc.perform(auth(get("/api/merchants/me/features"), L1_USER, UserRole.L1_VID))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(auth(get("/api/merchants/features/summary"), MID_USER, UserRole.MID))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(auth(get("/api/merchants"), MID_USER, UserRole.MID))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	@DisplayName("그룹 계정: 합계와 목록(상위 계층 포함, 기능 상태 필터)")
	void summaryAndList() throws Exception {
		mvc.perform(auth(get("/api/merchants/features/summary"), L1_USER, UserRole.L1_VID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(3))
				.andExpect(jsonPath("$.activeCount").value(2))
				.andExpect(jsonPath("$.features.smsRequest.available").value(1))
				.andExpect(jsonPath("$.features.smsRequest.unavailable").value(0))
				.andExpect(jsonPath("$.features.smsRequest.suspended").value(0))
				.andExpect(jsonPath("$.features.smsRequest.notApplicable").value(2))
				.andExpect(jsonPath("$.features.cashReceipt.suspended").value(1))
				.andExpect(jsonPath("$.features.cashReceipt.notApplicable").value(2))
				.andExpect(jsonPath("$.features.cancelRequest.available").value(1))
				.andExpect(jsonPath("$.features.cancelRequest.suspended").value(1))
				.andExpect(jsonPath("$.features.cancelRequest.notApplicable").value(1))
				.andExpect(jsonPath("$.support.kakaoChannelUrl").value(startsWith("https://pf.kakao.com/")));

		mvc.perform(auth(get("/api/merchants").param("feature", "smsRequest").param("featureState", "available"), L1_USER, UserRole.L1_VID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(1))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.items[0].merchantId").value("ZA00000001"))
				.andExpect(jsonPath("$.items[0].l1Vid").value(L1))
				.andExpect(jsonPath("$.items[0].gid").value("ZAG1"))
				.andExpect(jsonPath("$.items[0].features.smsRequest").value("available"))
				.andExpect(jsonPath("$.items[0].companyNumber").doesNotExist());

		mvc.perform(auth(get("/api/merchants").param("feature", "cancelRequest").param("featureState", "notApplicable"), L1_USER,
						UserRole.L1_VID))
				.andExpect(jsonPath("$.totalCount").value(1))
				.andExpect(jsonPath("$.items[0].merchantId").value("ZA00000002"));

		mvc.perform(auth(get("/api/merchants").param("status", "suspended"), L1_USER, UserRole.L1_VID))
				.andExpect(jsonPath("$.totalCount").value(1))
				.andExpect(jsonPath("$.items[0].merchantId").value("ZA00000003"))
				.andExpect(jsonPath("$.items[0].features.cashReceipt").value("suspended"));
	}

	@Test
	@DisplayName("가맹점 상세: MID 는 자기 것만, 그룹은 범위 안만(밖·없음은 400 MERCHANT_NOT_FOUND), 형식 오류는 400 BAD_REQUEST")
	void detail() throws Exception {
		mvc.perform(auth(get("/api/merchants/ZA00000001"), MID_USER, UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.merchantId").value("ZA00000001"))
				.andExpect(jsonPath("$.merchantName").value("테스트ZA00000001"))
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.paymentType").value(3))
				.andExpect(jsonPath("$.features.smsRequest").value("available"))
				.andExpect(jsonPath("$.features.cancelRequest").value("available"))
				.andExpect(jsonPath("$.settlement").doesNotExist())
				.andExpect(jsonPath("$.companyNumber").doesNotExist())
				.andExpect(jsonPath("$.l1Vid").doesNotExist());
		// MID 계정이 범위 안(같은 L1)의 다른 가맹점을 열면 없는 것과 같다
		mvc.perform(auth(get("/api/merchants/ZA00000002"), MID_USER, UserRole.MID))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MERCHANT_NOT_FOUND"));

		mvc.perform(auth(get("/api/merchants/ZA00000003"), L1_USER, UserRole.L1_VID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("suspended"))
				.andExpect(jsonPath("$.features.cashReceipt").value("suspended"));
		for (String other : new String[] {"ZA00000009", "ZA99999999"}) {
			mvc.perform(auth(get("/api/merchants/" + other), L1_USER, UserRole.L1_VID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("MERCHANT_NOT_FOUND"));
		}

		for (String malformed : new String[] {"ZA000000011", "ZA0000%21", "ZA0000 01"}) {
			mvc.perform(auth(get("/api/merchants/{id}", malformed), L1_USER, UserRole.L1_VID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
		}
	}

	@Test
	@DisplayName("범위 ID 가 없으면 조회 불가: 합계 0·빈 목록, MID 계정은 400 MERCHANT_NOT_FOUND")
	void noScope() throws Exception {
		mvc.perform(auth(get("/api/merchants/features/summary"), NO_SCOPE_USER, UserRole.L1_VID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(0))
				.andExpect(jsonPath("$.features.keyinRequest.available").value(0))
				.andExpect(jsonPath("$.features.cancelRequest.notApplicable").value(0));
		mvc.perform(auth(get("/api/merchants"), NO_SCOPE_USER, UserRole.L1_VID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(0))
				.andExpect(jsonPath("$.items").isEmpty());

		users.deleteById(MID_USER);
		insertUser(MID_USER, UserRole.MID, null, null);
		mvc.perform(auth(get("/api/merchants/me/features"), MID_USER, UserRole.MID))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MERCHANT_NOT_FOUND"));
	}

	@Test
	@DisplayName("입력 검증: 잘못된 기능·상태 값, 기능만 보냄, size 상한(50) 초과, 음수 page 는 400")
	void invalidParams() throws Exception {
		String[][] cases = {
				{"feature", "sms", "featureState", "available"},
				{"feature", "smsRequest", "featureState", "on"},
				{"feature", "smsRequest", "status", "active"},
				{"size", "51", "page", "0"},
				{"page", "-1", "size", "10"},
				{"status", "ACTIVE", "page", "0"},
		};
		for (String[] c : cases) {
			mvc.perform(auth(get("/api/merchants").param(c[0], c[1]).param(c[2], c[3]), L1_USER, UserRole.L1_VID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
		}
	}

	private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String userId, UserRole role) {
		AccessToken token = tokens.createAccessToken(userId, role.getCode(), "merchant-api-device");
		sessions.save(userId, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return request.header("Authorization", "Bearer " + token.getValue())
				.header("X-App-Version", "9.9.9")
				.header("X-App-Platform", "android");
	}

	private void insertUser(String userId, UserRole role, @Nullable String mid, @Nullable String vid) {
		UserEntity user = new UserEntity();
		user.setUserId(userId);
		user.setUserType(role.getCode());
		user.setMid(mid);
		user.setVid(vid);
		users.insert(user);
	}

	private void insertMerchant(String id, int type, int sms, int keyin, int use) {
		jdbc.update("INSERT INTO merchant (merchant_id, merchant_name, gid, vid, l1_vid, company_number, sms_flg, keyin_flg, use_flg,"
				+ " payment_type) VALUES (?, ?, 'ZAG1', ?, ?, 'ZA00000001', ?, ?, ?, ?)", id, "테스트" + id, L1, L1, sms, keyin, use, type);
	}
}
