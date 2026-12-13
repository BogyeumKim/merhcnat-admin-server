package com.korpay.merchant.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.support.security.UserRole;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 로그아웃(POST /api/auth/logout): 현재 세션의 토큰이면 세션과 목록 원소를 지우고, 그 밖(토큰 없음·무효·교체된 옛 토큰)은
 * 아무것도 지우지 않고 같은 200 {"loggedOut": true} 로 응답한다(멱등).
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class LogoutTest {

	private static final String USER = "zz_logout_test";
	private static final String SESSION_KEY = "{auth:session}:" + USER;
	private static final String INDEX_KEY = "{auth:session}:active";

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	@Autowired
	StringRedisTemplate redis;

	@AfterEach
	void cleanUp() {
		sessions.delete(USER);
	}

	@Test
	@DisplayName("현재 세션의 토큰: 세션·목록 원소를 지우고, 그 토큰의 다음 보호 요청은 401 SESSION_EXPIRED")
	void currentTokenDeletesSession(CapturedOutput output) throws Exception {
		String bearer = loginAndBearer();

		mvc.perform(post("/api/auth/logout").header("Authorization", bearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.loggedOut").value(true));

		assertThat(redis.hasKey(SESSION_KEY)).isFalse();
		assertThat(redis.opsForZSet().score(INDEX_KEY, USER)).isNull();
		mvc.perform(get("/api/home/summary").header("Authorization", bearer))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
		assertThat(output).contains("event=LOGOUT result=LOGGED_OUT status=200");
	}

	@Test
	@DisplayName("다른 기기로 교체된 옛 토큰: 200 이지만 새 기기의 세션은 지우지 않는다")
	void replacedTokenKeepsNewSession(CapturedOutput output) throws Exception {
		String oldBearer = loginAndBearer();
		String newBearer = loginAndBearer(); // 같은 사용자가 다른 기기에서 다시 로그인 → 세션 교체

		mvc.perform(post("/api/auth/logout").header("Authorization", oldBearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.loggedOut").value(true));

		assertThat(redis.hasKey(SESSION_KEY)).isTrue();
		mvc.perform(get("/api/home/summary").header("Authorization", newBearer))
				.andExpect(status().isOk());
		assertThat(output).contains("event=LOGOUT result=NO_SESSION status=200");
	}

	@Test
	@DisplayName("토큰 없음·무효 토큰: 200 (지울 세션 없음)")
	void noOrInvalidTokenSucceeds() throws Exception {
		mvc.perform(post("/api/auth/logout"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.loggedOut").value(true));
		mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer not.a.token"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.loggedOut").value(true));
	}

	@Test
	@DisplayName("같은 토큰으로 두 번 로그아웃해도 둘 다 200 (멱등)")
	void logoutIsIdempotent() throws Exception {
		String bearer = loginAndBearer();

		mvc.perform(post("/api/auth/logout").header("Authorization", bearer)).andExpect(status().isOk());
		mvc.perform(post("/api/auth/logout").header("Authorization", bearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.loggedOut").value(true));
	}

	/** 로그인 완료와 같은 상태(Access-Token 발급 + 현재 세션 등록)를 만든다 */
	private String loginAndBearer() {
		AccessToken token = tokens.createAccessToken(USER, UserRole.MID.getCode(), "logout-probe-device", Instant.now());
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return "Bearer " + token.getValue();
	}
}
