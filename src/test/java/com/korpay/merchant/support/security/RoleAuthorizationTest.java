package com.korpay.merchant.support.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 역할(user_type) 기반 인가: 업무 API 는 역할이 있어야 하고(없으면 403 FORBIDDEN), 계정 자체 관리 경로는 역할과 무관하며,
 * 컨트롤러의 {@code @PreAuthorize} 예외 규칙도 같은 403 FORBIDDEN 오류 응답으로 거부된다.
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@Import(RoleAuthorizationTest.RoleProbeController.class)
class RoleAuthorizationTest {

	private static final String USER = "zz_role_auth_test";

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	/** 실제 업무 컨트롤러가 생기기 전, @PreAuthorize 표기법을 검증하기 위한 테스트 전용 엔드포인트 */
	@TestConfiguration
	@RestController
	static class RoleProbeController {

		@PreAuthorize("hasAnyRole('CO_NO', 'MID')")
		@GetMapping("/api/test-role/merchant")
		String merchantOnly() {
			return "ok";
		}
	}

	@AfterEach
	void logout() {
		sessions.delete(USER);
	}

	@Test
	@DisplayName("역할 없음(사용 중지 10·NULL): 업무 API 는 403 FORBIDDEN")
	void noRoleIsForbiddenOnBusinessApi() throws Exception {
		for (Integer userType : new Integer[] {10, null, 7}) {
			mvc.perform(get("/api/home/summary").header("Authorization", bearer(userType)))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		}
	}

	@Test
	@DisplayName("역할 없음이어도 계정 자체 관리 경로(비밀번호 변경·기기)는 403 이 아니다")
	void accountPathsIgnoreRole() throws Exception {
		// 본문이 비어 400(입력 오류)이 나오면 인가는 통과한 것이다
		mvc.perform(post("/api/users/me/password").header("Authorization", bearer(10))
						.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/devices/me").header("Authorization", bearer(10))
						.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("업무 역할이 있으면 업무 API 를 통과한다")
	void roleUserPasses() throws Exception {
		mvc.perform(get("/api/home/summary").header("Authorization", bearer(UserRole.VGRP.getCode())))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("@PreAuthorize(hasAnyRole('CO_NO', 'MID')): 허용 역할은 200, 그 밖의 역할은 403 FORBIDDEN")
	void preAuthorizeAllowsAndDenies() throws Exception {
		mvc.perform(get("/api/test-role/merchant").header("Authorization", bearer(UserRole.MID.getCode())))
				.andExpect(status().isOk());
		mvc.perform(get("/api/test-role/merchant").header("Authorization", bearer(UserRole.CO_NO.getCode())))
				.andExpect(status().isOk());
		mvc.perform(get("/api/test-role/merchant").header("Authorization", bearer(UserRole.L1_VID.getCode())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	/** 지정한 user_type 으로 Access-Token 을 만들고 현재 세션으로 등록한다 */
	private String bearer(@Nullable Integer userType) {
		AccessToken token = tokens.createAccessToken(USER, userType, "role-probe-device", Instant.now());
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return "Bearer " + token.getValue();
	}
}
