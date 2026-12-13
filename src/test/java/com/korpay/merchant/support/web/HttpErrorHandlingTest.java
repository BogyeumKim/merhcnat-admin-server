package com.korpay.merchant.support.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 공격자가 임의의 경로·메서드·헤더·본문을 보냈을 때 항상 오류 응답(ErrorResponse: Problem Details 모양 type·title·status·detail·code) + 올바른 4xx 가 나가는지 검증한다.
 * 허용하지 않는 메서드(GET·POST·DELETE 외)는 인증과 무관하게 먼저 405, 그 밖의 비인증 요청은 경로 존재 여부와 상관없이 401,
 * 인증된 요청은 404/405/406/415/400/413 으로 구분된다.
 */
@ActiveProfiles("local") // DB·Redis 접속 정보와 테스트용 비밀 값은 application-local.yaml 에 있다
@SpringBootTest
@AutoConfigureMockMvc
@Import(HttpErrorHandlingTest.ProbeController.class)
class HttpErrorHandlingTest {

	private static final String USER = "probe_user_test";

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	private String bearer;

	/** 필수 쿼리 파라미터 누락·타입 불일치를 검증하기 위한 테스트 전용 엔드포인트(인증 필요 경로) */
	@TestConfiguration
	@RestController
	static class ProbeController {

		@GetMapping("/api/test-probe/param")
		String param(@RequestParam int n) {
			return String.valueOf(n);
		}

		/** 서비스 안에서 Redis 장애가 난 상황 */
		@GetMapping("/api/test-probe/redis-down")
		String redisDown(@RequestParam String kind) {
			throw switch (kind) {
				case "connection" -> new RedisConnectionFailureException("down");
				case "system" -> new RedisSystemException("down", new IllegalStateException());
				default -> new DataAccessResourceFailureException("db down");
			};
		}
	}

	@BeforeEach
	void login() {
		AccessToken token = tokens.createAccessToken(USER, 1, "probe-device", Instant.now());
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		bearer = "Bearer " + token.getValue();
	}

	@AfterEach
	void logout() {
		sessions.delete(USER);
	}

	// ── 허용 메서드 밖(GET·POST·DELETE 외): 인증·경로와 무관하게 405 ──

	@Test
	void disallowedMethodsAre405BeforeAuthentication() throws Exception {
		for (HttpMethod method : new HttpMethod[] {HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.HEAD, HttpMethod.OPTIONS}) {
			for (String path : new String[] {"/api/devices/me", "/api/auth/login", "/api/nope"}) {
				expectSecurityHeaders(expectEnvelope(mvc.perform(request(method, path)), 405, "METHOD_NOT_ALLOWED")
						.andExpect(header().string("Allow", "GET, POST, DELETE")));
				expectEnvelope(mvc.perform(auth(request(method, path))), 405, "METHOD_NOT_ALLOWED")
						.andExpect(header().string("Allow", "GET, POST, DELETE"));
			}
		}
	}

	// ── 비인증: 어떤 경로·메서드든 401 (경로 존재 여부를 숨긴다) ──

	@Test
	void unauthenticatedRequestsAreAlways401() throws Exception {
		for (String path : new String[] {"/", "/error", "/actuator", "/actuator/env", "/actuator/info", "/favicon.ico",
				"/index.html", "/api/nope", "/api/home/summary"}) {
			expectEnvelope(mvc.perform(get(path)), 401, "UNAUTHORIZED");
		}
		expectEnvelope(mvc.perform(delete("/api/home/summary")), 401, "UNAUTHORIZED");
		expectEnvelope(mvc.perform(post("/api/nope").contentType(MediaType.APPLICATION_JSON).content("{}")), 401, "UNAUTHORIZED");
	}

	// ── 보안 헤더(Spring Security 기본값): 성공·실패 응답 모두. HSTS 는 HTTPS 요청(프록시 X-Forwarded-Proto 반영)에만 ──

	@Test
	void securityHeadersOnSuccessAndFailure() throws Exception {
		for (ResultActions result : new ResultActions[] {
				mvc.perform(auth(get("/api/test-probe/param").param("n", "1")).secure(true)).andExpect(status().isOk()),
				mvc.perform(get("/api/home/summary").secure(true)).andExpect(status().isUnauthorized())}) {
			result.andExpect(header().string("X-Content-Type-Options", "nosniff"))
					.andExpect(header().string("X-Frame-Options", "DENY"))
					.andExpect(header().string("Cache-Control", containsString("no-store")))
					.andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")));
		}
		// Security 처리기(401)가 ErrorResponseWriter 로 쓴 응답도 헤더가 중복되지 않는다
		expectSecurityHeaders(mvc.perform(get("/api/home/summary")));
	}

	/** Security 필터보다 앞에서 거부된 응답에도 같은 보안 헤더가 한 번씩만 붙는다 */
	private static ResultActions expectSecurityHeaders(ResultActions result) throws Exception {
		return result.andExpect(header().stringValues("X-Content-Type-Options", "nosniff"))
				.andExpect(header().stringValues("X-Frame-Options", "DENY"))
				.andExpect(header().stringValues("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate"));
	}

	// ── 헬스체크: 인증 없이 열려 있고, 상태 외의 정보(구성 요소·상세)는 내보내지 않는다 ──

	@Test
	void healthIsOpenWithoutDetails() throws Exception {
		mvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components").doesNotExist())
				.andExpect(jsonPath("$.details").doesNotExist());
	}

	// ── 인증된 요청 ──

	@Test
	void unknownPathIs404() throws Exception {
		expectEnvelope(mvc.perform(auth(get("/api/nope"))), 404, "NOT_FOUND");
		expectEnvelope(mvc.perform(auth(get("/error"))), 404, "NOT_FOUND"); // /error 직접 호출
	}

	@Test
	void wrongMethodIs405WithAllowHeader() throws Exception {
		expectEnvelope(mvc.perform(auth(delete("/api/home/summary"))), 405, "METHOD_NOT_ALLOWED")
				.andExpect(header().string("Allow", containsString("GET")));
	}

	@Test
	void unsupportedContentTypeIs415() throws Exception {
		expectEnvelope(mvc.perform(auth(post("/api/devices/me")).contentType(MediaType.TEXT_PLAIN).content("x")),
				415, "UNSUPPORTED_MEDIA_TYPE");
	}

	@Test
	void unacceptableAcceptIs406AndStillJson() throws Exception {
		expectEnvelope(mvc.perform(auth(get("/api/home/summary")).accept(MediaType.APPLICATION_XML)), 406, "NOT_ACCEPTABLE");
	}

	@Test
	void malformedBodiesAre400() throws Exception {
		expectEnvelope(mvc.perform(auth(post("/api/devices/me")).contentType(MediaType.APPLICATION_JSON).content("{bad")),
				400, "BAD_REQUEST");
		expectEnvelope(mvc.perform(auth(post("/api/devices/me")).contentType(MediaType.APPLICATION_JSON)), 400, "BAD_REQUEST");
		expectEnvelope(mvc.perform(auth(post("/api/devices/me")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"deviceSecret\":{\"a\":1}}")), 400, "BAD_REQUEST");
	}

	@Test
	void missingOrMistypedParamIs400() throws Exception {
		expectEnvelope(mvc.perform(auth(get("/api/test-probe/param"))), 400, "BAD_REQUEST");
		expectEnvelope(mvc.perform(auth(get("/api/test-probe/param").param("n", "abc"))), 400, "BAD_REQUEST");
	}

	@Test
	void redisFailureInServiceIs503ButDbFailureStays500() throws Exception {
		expectEnvelope(mvc.perform(auth(get("/api/test-probe/redis-down").param("kind", "connection"))), 503,
				"SESSION_STORE_UNAVAILABLE");
		expectEnvelope(mvc.perform(auth(get("/api/test-probe/redis-down").param("kind", "system"))), 503,
				"SESSION_STORE_UNAVAILABLE");
		expectEnvelope(mvc.perform(auth(get("/api/test-probe/redis-down").param("kind", "db"))), 500, "INTERNAL_ERROR");
	}

	// ── 공개 엔드포인트(/api/auth/**) ──

	@Test
	void publicEndpointsGetSameTreatment() throws Exception {
		expectEnvelope(mvc.perform(get("/api/auth/login")), 405, "METHOD_NOT_ALLOWED")
				.andExpect(header().string("Allow", containsString("POST")));
		expectEnvelope(mvc.perform(post("/api/auth/login").contentType(MediaType.TEXT_PLAIN).content("x")),
				415, "UNSUPPORTED_MEDIA_TYPE");
		expectEnvelope(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{bad")),
				400, "BAD_REQUEST");
		expectEnvelope(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_XML).content("{}")), 400, "BAD_REQUEST");
	}

	// ── 본문 크기 ──

	@Test
	void oversizedBodyIs413() throws Exception {
		String big = "{\"userId\":\"" + "a".repeat(70 * 1024) + "\"}";
		expectSecurityHeaders(expectEnvelope(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(big)),
				413, "PAYLOAD_TOO_LARGE"));
	}

	// ── 방화벽(StrictHttpFirewall) 거부 ──

	@Test
	void firewallRejectionsAre400Envelope() throws Exception {
		for (String uri : new String[] {"/api//home/summary", "/api/home;x=1/summary", "/api/%2e%2e/home"}) {
			expectEnvelope(mvc.perform(get("/").with(r -> {
				r.setRequestURI(uri);
				return r;
			})), 400, "BAD_REQUEST");
			expectSecurityHeaders(mvc.perform(get("/").with(r -> {
				r.setRequestURI(uri);
				return r;
			})));
		}
	}

	private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder) {
		return builder.header("Authorization", bearer);
	}

	private static ResultActions expectEnvelope(ResultActions result, int status, String code) throws Exception {
		return result.andExpect(status().is(status))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("about:blank"))
				.andExpect(jsonPath("$.title").isString())
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.detail").isString())
				.andExpect(jsonPath("$.code").value(code));
	}
}
