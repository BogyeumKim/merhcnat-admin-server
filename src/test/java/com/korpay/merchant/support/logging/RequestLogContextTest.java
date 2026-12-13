package com.korpay.merchant.support.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.support.security.UserRole;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 요청 로그 문맥: 모든 로그 줄의 MDC(client.ip, 인증 뒤 user.id·session.id·device.id)와 응답 X-Request-Id(= 로그의 traceId).
 * 405·413·401 처럼 인증·MVC 앞에서 끝나는 응답에도 붙고, 요청이 끝나면 MDC 는 비워진다.
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
class RequestLogContextTest {

	private static final String USER = "zz_logctx_test";
	private static final String DEVICE_ID_HASH = Sha256.hex("logctx-probe-device");

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	private Logger root() {
		LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		return context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
	}

	@BeforeEach
	void attach() {
		appender.start();
		root().addAppender(appender);
	}

	@AfterEach
	void detach() {
		root().detachAppender(appender);
		sessions.delete(USER);
	}

	@Test
	@DisplayName("인증된 요청: 로그 줄에 user.id(원문)·session.id(jti 해시 12자)·device.id(기기 해시 8자)·client.ip, X-Request-Id = traceId")
	void authenticatedRequestCarriesUserContext() throws Exception {
		AccessToken token = tokens.createAccessToken(USER, UserRole.MID.getCode(), DEVICE_ID_HASH, Instant.now());
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));

		MvcResult result = mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token.getValue()))
				.andExpect(status().isOk())
				.andReturn();

		Map<String, String> audit = mdcOf("AUTH_AUDIT");
		assertThat(audit)
				.containsEntry(RequestLogContext.USER_ID, USER)
				.containsEntry(RequestLogContext.SESSION_ID, Sha256.hex(token.getJti()).substring(0, 12))
				.containsEntry(RequestLogContext.DEVICE_ID, DEVICE_ID_HASH.substring(0, 8))
				.containsKey(RequestLogContext.CLIENT_IP);
		assertRequestIdIsLoggedTraceId(result, audit);
		assertMdcCleared();
	}

	@Test
	@DisplayName("비인증 401: client.ip 만 있고 user.id 는 없다, X-Request-Id = traceId")
	void unauthenticatedHasIpOnly() throws Exception {
		MvcResult result = mvc.perform(get("/api/home/summary")).andExpect(status().isUnauthorized()).andReturn();

		Map<String, String> line = mdcOf("SecurityErrorHandler");
		assertThat(line).containsKey(RequestLogContext.CLIENT_IP).doesNotContainKey(RequestLogContext.USER_ID);
		assertRequestIdIsLoggedTraceId(result, line);
		assertMdcCleared();
	}

	@Test
	@DisplayName("로그인 요청: 틀린(없는) 아이디도 입력값(앞뒤 공백 제거) 그대로 user.id 에 남는다")
	void loginRequestCarriesEnteredUserId() throws Exception {
		String body = """
				{"userId":"  zz_logctx_no_such_user ","password":"Wrong1234!","device":{"deviceId":"logctx-device","platform":"IOS"}}
				""";
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());

		assertThat(mdcOf("AUTH_AUDIT")).containsEntry(RequestLogContext.USER_ID, "zz_logctx_no_such_user");
		assertMdcCleared();
	}

	@Test
	@DisplayName("405(메서드 필터)·413(본문 상한)도 X-Request-Id = 그 WARN 줄의 traceId")
	void earlyErrorResponsesHaveRequestId() throws Exception {
		MvcResult notAllowed = mvc.perform(put("/api/devices/me")).andExpect(status().isMethodNotAllowed()).andReturn();
		assertRequestIdIsLoggedTraceId(notAllowed, mdcOf("HttpMethodFilter"));

		appender.list.clear();
		MvcResult tooLarge = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("x".repeat(70_000)))
				.andExpect(status().isPayloadTooLarge())
				.andReturn();
		assertRequestIdIsLoggedTraceId(tooLarge, mdcOf("RequestBodyLimitFilter"));
		assertMdcCleared();
	}

	@Test
	@DisplayName("200 응답에도 X-Request-Id")
	void successHasRequestId() throws Exception {
		MvcResult result = mvc.perform(post("/api/auth/logout")).andExpect(status().isOk()).andReturn();
		assertThat(result.getResponse().getHeader(RequestLogContextFilter.REQUEST_ID_HEADER)).matches("[0-9a-f]{32}");
	}

	/** 그 로거(이름 끝)가 남긴 마지막 줄의 MDC */
	private Map<String, String> mdcOf(String loggerSuffix) {
		List<ILoggingEvent> events = appender.list.stream().filter(e -> e.getLoggerName().endsWith(loggerSuffix)).toList();
		assertThat(events).as(loggerSuffix + " 로그 줄").isNotEmpty();
		return events.getLast().getMDCPropertyMap();
	}

	private static void assertRequestIdIsLoggedTraceId(MvcResult result, Map<String, String> mdc) {
		String requestId = result.getResponse().getHeader(RequestLogContextFilter.REQUEST_ID_HEADER);
		assertThat(requestId).matches("[0-9a-f]{32}");
		assertThat(mdc).containsEntry("traceId", requestId);
	}

	private static void assertMdcCleared() {
		assertThat(MDC.get(RequestLogContext.CLIENT_IP)).isNull();
		assertThat(MDC.get(RequestLogContext.USER_ID)).isNull();
		assertThat(MDC.get(RequestLogContext.SESSION_ID)).isNull();
		assertThat(MDC.get(RequestLogContext.DEVICE_ID)).isNull();
	}
}
