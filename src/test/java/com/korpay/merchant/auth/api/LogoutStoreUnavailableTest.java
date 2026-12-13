package com.korpay.merchant.auth.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.support.security.UserRole;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 세션 저장소(Redis)에 접근할 수 없으면 로그아웃도 다른 인증 요청과 같게 503 SESSION_STORE_UNAVAILABLE 이다. */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
class LogoutStoreUnavailableTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@MockitoBean
	SessionStore sessions;

	@Test
	@DisplayName("Bearer 토큰이 있는데 Redis 장애로 세션을 확인할 수 없으면 503 SESSION_STORE_UNAVAILABLE")
	void storeUnavailableIs503() throws Exception {
		given(sessions.checkAndExtend(anyString(), anyString(), any()))
				.willThrow(new RedisConnectionFailureException("redis down"));
		String token = tokens.createAccessToken("zz_logout_down", UserRole.MID.getCode(), "probe", Instant.now()).getValue();

		mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("SESSION_STORE_UNAVAILABLE"));
	}

	@Test
	@DisplayName("토큰이 없으면 Redis 를 쓰지 않으므로 장애여도 200")
	void noTokenSucceedsWithoutStore() throws Exception {
		mvc.perform(post("/api/auth/logout"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.loggedOut").value(true));
	}
}
