package com.korpay.merchant.notification.api;

import static com.korpay.merchant.notification.NotificationTestTable.insert;
import static com.korpay.merchant.notification.NotificationTestTable.readAt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.notification.NotificationTestTable;
import com.korpay.merchant.support.security.UserRole;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 알림함 API: 응답 형태, 커서 이어 받기, 안 읽은 수, 읽음·모두 읽음, 남의 알림, 입력 검증, 권한. 로컬 DB 에 임시 행(zz_notif_*) */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
class NotificationApiTest {

	private static final String ME = NotificationTestTable.USER_PREFIX + "api_me";
	private static final String OTHER = NotificationTestTable.USER_PREFIX + "api_other";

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

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		NotificationTestTable.ensure(jdbc);
		NotificationTestTable.cleanUp(jdbc);
	}

	@AfterEach
	void tearDown() {
		NotificationTestTable.cleanUp(jdbc);
		sessions.delete(ME);
		sessions.delete(OTHER);
	}

	@Test
	@DisplayName("목록: 최신순 한 페이지 + nextCursor 로 이어 받기, 마지막 페이지는 nextCursor 생략·hasNext=false")
	void listWithCursor() throws Exception {
		long payment = insert(jdbc, ME, "payment", now.minusMinutes(1), "payment", "pay_test_1", null);
		insert(jdbc, ME, "security", now.minusMinutes(2), null, null, now.minusMinutes(1));
		long notice = insert(jdbc, ME, "notice", now.minusMinutes(3), "notice", "3", null);
		insert(jdbc, ME, "payment", now.minusDays(91), null, null, null); // 보관 기간 지남

		String first = mvc.perform(auth(get("/api/notifications").param("size", "2"), ME, UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].id").value(String.valueOf(payment)))
				.andExpect(jsonPath("$.items[0].category").value("payment"))
				.andExpect(jsonPath("$.items[0].title").value("테스트 알림"))
				.andExpect(jsonPath("$.items[0].body").value("테스트 본문입니다."))
				.andExpect(jsonPath("$.items[0].createdAt").value(now.minusMinutes(1).toString()))
				.andExpect(jsonPath("$.items[0].read").value(false))
				.andExpect(jsonPath("$.items[0].target.type").value("payment"))
				.andExpect(jsonPath("$.items[0].target.id").value("pay_test_1"))
				.andExpect(jsonPath("$.items[1].category").value("security"))
				.andExpect(jsonPath("$.items[1].read").value(true))
				.andExpect(jsonPath("$.items[1].target").doesNotExist())
				.andExpect(jsonPath("$.hasNext").value(true))
				.andExpect(jsonPath("$.totalCount").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		String cursor = JsonPath.read(first, "$.nextCursor");

		mvc.perform(auth(get("/api/notifications").param("size", "2").param("cursor", cursor), ME, UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(String.valueOf(notice)))
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.nextCursor").doesNotExist());

		mvc.perform(auth(get("/api/notifications").param("category", "notice"), ME, UserRole.MID))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].category").value("notice"));
	}

	@Test
	@DisplayName("안 읽은 수 → 한 건 읽음(멱등) → 모두 읽음(upToId 까지)")
	void unreadAndRead() throws Exception {
		long older = insert(jdbc, ME, "payment", now.minusMinutes(3), null, null, null);
		long upTo = insert(jdbc, ME, "settlement", now.minusMinutes(2), null, null, null);
		long arrivedLater = insert(jdbc, ME, "payment", now.minusMinutes(1), null, null, null);

		mvc.perform(auth(get("/api/notifications/unread-count"), ME, UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(3))
				.andExpect(jsonPath("$.byCategory").doesNotExist());

		for (int i = 0; i < 2; i++) {
			mvc.perform(auth(post("/api/notifications/{id}/read", older), ME, UserRole.MID))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.read").value(true));
		}

		mvc.perform(auth(readAll("{\"upToId\":\"" + upTo + "\"}"), ME, UserRole.MID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.updatedCount").value(1));
		assertThat(readAt(jdbc, arrivedLater)).isNull();

		mvc.perform(auth(get("/api/notifications/unread-count"), ME, UserRole.MID))
				.andExpect(jsonPath("$.unreadCount").value(1));
	}

	@Test
	@DisplayName("남의 알림·없는 알림은 400 NOTIFICATION_NOT_FOUND(읽음·모두 읽음 모두), 남의 알림은 바뀌지 않는다")
	void othersNotification() throws Exception {
		long others = insert(jdbc, OTHER, "payment", now.minusMinutes(1), null, null, null);

		mvc.perform(auth(post("/api/notifications/{id}/read", others), ME, UserRole.MID))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		mvc.perform(auth(readAll("{\"upToId\":\"" + others + "\"}"), ME, UserRole.MID))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		mvc.perform(auth(post("/api/notifications/{id}/read", 999_999_999_999L), ME, UserRole.MID))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		assertThat(readAt(jdbc, others)).isNull();
	}

	@Test
	@DisplayName("입력 검증: 잘못된 종류·size·깨진 cursor·숫자 아닌 id·upToId 없음은 400")
	void invalidInput() throws Exception {
		String[][] listCases = {{"category", "PAYMENT"}, {"category", "marketing"}, {"size", "51"}, {"size", "0"},
				{"cursor", "!!!"}, {"cursor", "bm90LWEtY3Vyc29y"}};
		for (String[] c : listCases) {
			mvc.perform(auth(get("/api/notifications").param(c[0], c[1]), ME, UserRole.MID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
		}
		mvc.perform(auth(post("/api/notifications/abc/read"), ME, UserRole.MID))
				.andExpect(status().isBadRequest());
		for (String body : new String[] {"{}", "{\"upToId\":\"abc\"}", "{\"upToId\":\"1\",\"category\":\"x\"}"}) {
			mvc.perform(auth(readAll(body), ME, UserRole.MID))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
		}
	}

	@Test
	@DisplayName("권한: 업무 역할이 없으면 403 FORBIDDEN, 토큰이 없으면 401")
	void access() throws Exception {
		mvc.perform(auth(get("/api/notifications"), ME, null))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(get("/api/notifications/unread-count").header("X-App-Version", "9.9.9").header("X-App-Platform", "android"))
				.andExpect(status().isUnauthorized());
		mvc.perform(auth(get("/api/notifications"), ME, UserRole.VGRP))
				.andExpect(status().isOk());
	}

	private static MockHttpServletRequestBuilder readAll(String body) {
		return post("/api/notifications/read-all").contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String userId, UserRole role) {
		Integer userType = role == null ? 10 : role.getCode();
		AccessToken token = tokens.createAccessToken(userId, userType, "notification-api-device", Instant.now());
		sessions.save(userId, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return request.header("Authorization", "Bearer " + token.getValue())
				.header("X-App-Version", "9.9.9")
				.header("X-App-Platform", "android");
	}
}
