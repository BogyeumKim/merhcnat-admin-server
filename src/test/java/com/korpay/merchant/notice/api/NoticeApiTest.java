package com.korpay.merchant.notice.api;

import static com.korpay.merchant.notice.NoticeTestTable.insert;
import static org.assertj.core.api.Assumptions.assumeThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.notice.NoticeTestTable;
import com.korpay.merchant.support.security.UserRole;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
 * 공지 API·홈 요약의 공지 블록: 목록(커서·종류 필터), 상세(노출 밖 400), 팝업 category, 홈 latestNotice(일반)·installmentNotice(무이자),
 * 입력 검증, 권한. 로컬 DB 에 임시 공지 행(zz_notice_*, 미래 시각이라 기존 공지보다 최신)
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
class NoticeApiTest {

	private static final String ME = "zz_notice_api_me";

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	Clock clock;

	private LocalDateTime now;
	private LocalDateTime base;

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		base = now.plusDays(10);
		NoticeTestTable.ensure(jdbc);
		NoticeTestTable.cleanUp(jdbc);
	}

	@AfterEach
	void tearDown() {
		NoticeTestTable.cleanUp(jdbc);
		sessions.delete(ME);
	}

	@Test
	@DisplayName("목록: 최신순 + nextCursor 로 이어 받기, 종류 필터, 항목은 id·category·title·date 만")
	void listWithCursorAndFilter() throws Exception {
		long general = insert(jdbc, "general", "general", base);
		long installment = insert(jdbc, "installment", "installment", base.plusMinutes(1));

		String first = mvc.perform(auth(get("/api/notices").param("size", "1"), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(String.valueOf(installment)))
				.andExpect(jsonPath("$.items[0].category").value("installment"))
				.andExpect(jsonPath("$.items[0].title").value(NoticeTestTable.TITLE_PREFIX + "installment"))
				.andExpect(jsonPath("$.items[0].date").value(base.toLocalDate().toString()))
				.andExpect(jsonPath("$.items[0].body").doesNotExist())
				.andExpect(jsonPath("$.hasNext").value(true))
				.andReturn().getResponse().getContentAsString();
		String cursor = JsonPath.read(first, "$.nextCursor");

		mvc.perform(auth(get("/api/notices").param("size", "1").param("cursor", cursor), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].id").value(String.valueOf(general)));

		mvc.perform(auth(get("/api/notices").param("category", "general").param("size", "1"), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].id").value(String.valueOf(general)))
				.andExpect(jsonPath("$.items[0].category").value("general"));
	}

	@Test
	@DisplayName("상세: 노출 중이면 본문·date, 기간 밖·비활성·없는 공지는 400 NOTICE_NOT_FOUND")
	void detail() throws Exception {
		long visible = insert(jdbc, "visible", "installment", base);
		long ended = insert(jdbc, "ended", "general", base, true, null, now.minusMinutes(1), false, 0);
		long inactive = insert(jdbc, "inactive", "general", base, false, null, null, false, 0);

		mvc.perform(auth(get("/api/notices/{id}", visible), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(String.valueOf(visible)))
				.andExpect(jsonPath("$.category").value("installment"))
				.andExpect(jsonPath("$.body").value("테스트 본문입니다."))
				.andExpect(jsonPath("$.date").value(base.toLocalDate().toString()))
				.andExpect(jsonPath("$.image").doesNotExist());
		for (long id : new long[] {ended, inactive, 999_999_999_999L}) {
			mvc.perform(auth(get("/api/notices/{id}", id), UserRole.MID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("NOTICE_NOT_FOUND"));
		}
	}

	@Test
	@DisplayName("팝업 공지에 category 가 들어간다")
	void popupHasCategory() throws Exception {
		long popup = insert(jdbc, "popup", "installment", base, true, null, null, true, -1_000_000);

		mvc.perform(auth(get("/api/notices/popup"), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.notices[0].id").value(String.valueOf(popup)))
				.andExpect(jsonPath("$.notices[0].category").value("installment"));
	}

	@Test
	@DisplayName("홈 요약: latestNotice 는 일반 공지 최신, installmentNotice 는 무이자 공지 최신")
	void homeNotices() throws Exception {
		long general = insert(jdbc, "general", "general", base);
		long installment = insert(jdbc, "installment", "installment", base.plusMinutes(1));

		mvc.perform(auth(get("/api/home/summary"), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.latestNotice.id").value(String.valueOf(general)))
				.andExpect(jsonPath("$.installmentNotice.id").value(String.valueOf(installment)))
				.andExpect(jsonPath("$.installmentNotice.title").value(NoticeTestTable.TITLE_PREFIX + "installment"))
				.andExpect(jsonPath("$.installmentNotice.date").value(base.plusMinutes(1).toLocalDate().toString()));
	}

	@Test
	@DisplayName("홈 요약: 노출 중인 무이자 공지가 없으면 installmentNotice 생략")
	void homeWithoutInstallment() throws Exception {
		assumeThat(otherVisibleInstallments()).as("로컬 DB 에 테스트 밖 무이자 공지가 없을 때만").isZero();
		insert(jdbc, "ended_installment", "installment", base, true, null, now.minusMinutes(1), false, 0);

		mvc.perform(auth(get("/api/home/summary"), UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.installmentNotice").doesNotExist());
	}

	@Test
	@DisplayName("입력 검증·권한: 모르는 종류·size·깨진 cursor·숫자 아닌 id 는 400, 업무 역할 없으면 403")
	void invalidInputAndAccess() throws Exception {
		String[][] cases = {{"category", "GENERAL"}, {"category", "marketing"}, {"size", "0"}, {"size", "51"}, {"cursor", "!!!"},
				{"cursor", "bm90LWEtY3Vyc29y"}};
		for (String[] c : cases) {
			mvc.perform(auth(get("/api/notices").param(c[0], c[1]), UserRole.MID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
		}
		mvc.perform(auth(get("/api/notices/abc"), UserRole.MID))
				.andExpect(status().isBadRequest());
		mvc.perform(auth(get("/api/notices"), null))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(auth(get("/api/notices/1"), null))
				.andExpect(status().isForbidden());
	}

	private int otherVisibleInstallments() {
		Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM notice WHERE category = 'installment' AND active = 1"
				+ " AND (start_at IS NULL OR start_at <= ?) AND (end_at IS NULL OR end_at >= ?) AND title NOT LIKE 'zz\\_notice\\_%'",
				Integer.class, now, now);
		return count == null ? 0 : count;
	}

	private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, @Nullable UserRole role) {
		Integer userType = role == null ? 10 : role.getCode();
		AccessToken token = tokens.createAccessToken(ME, userType, "notice-api-device", Instant.now());
		sessions.save(ME, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return request.header("Authorization", "Bearer " + token.getValue())
				.header("X-App-Version", "9.9.9")
				.header("X-App-Platform", "android");
	}
}
