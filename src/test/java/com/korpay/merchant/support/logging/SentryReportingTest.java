package com.korpay.merchant.support.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.appstatus.application.AppStatusSnapshot;
import com.korpay.merchant.appstatus.domain.model.AppStatus;
import com.korpay.merchant.appstatus.domain.model.MaintenanceWindow;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.CommonErrorCode;
import io.sentry.Hint;
import io.sentry.ITransportFactory;
import io.sentry.NoOpTransportFactory;
import io.sentry.Sentry;
import io.sentry.SentryEvent;
import io.sentry.SentryLevel;
import io.sentry.SentryOptions;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sentry 를 켠 상태(가짜 DSN, 전송은 NoOp)에서 무엇이 이벤트가 되는지 확인한다. 전송 직전 단계(beforeSend = {@link SentryEventScrubber})
 * 호출로 판단한다: 5xx 는 한 번(ERROR 로그 → Logback 연동, 예외 리졸버 아님), 업무 4xx·MVC 4xx·405·401·503 MAINTENANCE 는 0번.
 */
@ActiveProfiles("local")
@SpringBootTest(properties = "sentry.dsn=https://public@sentry.invalid/1")
@AutoConfigureMockMvc
@Import({SentryReportingTest.ProbeController.class, SentryReportingTest.NoOpTransport.class})
@DirtiesContext // 전역 Sentry 를 이 클래스 뒤에 닫는다
class SentryReportingTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	Clock clock;

	@MockitoSpyBean
	SentryEventScrubber scrubber;

	@MockitoBean
	AppStatusSnapshot snapshot;

	@Test
	@DisplayName("release 는 merchant-server@<Gradle 버전>+<git 짧은 SHA>, environment 는 기본 local")
	void releaseAndEnvironmentFollowSentryNaming() {
		SentryOptions options = Sentry.getCurrentScopes().getOptions();

		assertThat(options.getRelease()).matches("merchant-server@[^+@]+\\+([0-9a-f]{7,40}|unknown)");
		assertThat(options.getEnvironment()).isEqualTo("local");
	}

	@TestConfiguration
	static class NoOpTransport {

		@Bean
		ITransportFactory sentryNoOpTransportFactory() {
			return NoOpTransportFactory.getInstance();
		}
	}

	@TestConfiguration
	@RestController
	static class ProbeController {

		@GetMapping("/api/auth/test-sentry/boom")
		String boom() {
			throw new IllegalStateException("probe failure");
		}

		@GetMapping("/api/auth/test-sentry/db")
		String db() {
			throw new DataIntegrityViolationException("Duplicate entry 'zz_sentry_probe' for key 'uq'");
		}

		@GetMapping("/api/auth/test-sentry/business")
		String business() {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT);
		}
	}

	@BeforeEach
	void normalStatus() {
		given(snapshot.current()).willReturn(AppStatus.of(List.of(), List.of()));
	}

	private SentryEvent sentEvent() {
		ArgumentCaptor<SentryEvent> captor = ArgumentCaptor.forClass(SentryEvent.class);
		verify(scrubber).execute(captor.capture(), any(Hint.class));
		return captor.getValue();
	}

	@Test
	@DisplayName("500: ERROR 로그가 이벤트 한 건, trace_id = X-Request-Id, 요청은 메서드·경로만, user·MDC 없음")
	void serverErrorIsReportedOnceWithTraceId() throws Exception {
		MvcResult result = mvc.perform(get("/api/auth/test-sentry/boom").queryParam("phone", "01012345678")
						.header("X-Custom", "secret").cookie(new Cookie("SESSION", "secret")))
				.andExpect(status().isInternalServerError())
				.andReturn();

		SentryEvent event = sentEvent();
		assertThat(event.getLevel()).isEqualTo(SentryLevel.ERROR);
		assertThat(event.getLogger()).isEqualTo("com.korpay.merchant.support.exception.GlobalExceptionHandler");
		assertThat(event.getTag(SentryEventScrubber.TRACE_ID_TAG))
				.matches("[0-9a-f]{32}")
				.isEqualTo(result.getResponse().getHeader(RequestLogContextFilter.REQUEST_ID_HEADER));
		Request request = event.getRequest();
		assertThat(request).isNotNull();
		assertThat(request.getMethod()).isEqualTo("GET");
		assertThat(request.getUrl()).endsWith("/api/auth/test-sentry/boom");
		assertThat(request.getQueryString()).isNull();
		assertThat(request.getHeaders()).isNull();
		assertThat(request.getCookies()).isNull();
		assertThat(event.getUser()).isNull();
		assertThat(event.getServerName()).isNull();
		assertThat(event.getContexts().get("MDC")).isNull();
		assertThat(event.getExceptions()).extracting(SentryException::getValue).contains("probe failure");
	}

	@Test
	@DisplayName("DB 예외 500: 예외 메시지(바인딩 값)를 지우고 보낸다")
	void persistenceErrorMessageIsRemoved() throws Exception {
		mvc.perform(get("/api/auth/test-sentry/db")).andExpect(status().isInternalServerError());

		SentryEvent event = sentEvent();
		assertThat(event.getExceptions()).isNotEmpty();
		assertThat(event.getExceptions()).extracting(SentryException::getValue).containsOnlyNulls();
	}

	@Test
	@DisplayName("업무 400·형식 오류 400·없는 경로 404·405·401 은 이벤트가 아니다")
	void clientErrorsAreNotReported() throws Exception {
		mvc.perform(get("/api/auth/test-sentry/business")).andExpect(status().isBadRequest());
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/auth/test-sentry/none")).andExpect(status().isNotFound());
		mvc.perform(put("/api/auth/login")).andExpect(status().isMethodNotAllowed());
		mvc.perform(get("/api/home/summary")).andExpect(status().isUnauthorized());

		verify(scrubber, never()).execute(any(SentryEvent.class), any(Hint.class));
	}

	@Test
	@DisplayName("503 MAINTENANCE 는 이벤트가 아니다")
	void maintenanceIsNotReported() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		given(snapshot.current()).willReturn(AppStatus.of(List.of(MaintenanceWindow.of(now.minusMinutes(1), now.plusMinutes(1))), List.of()));

		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isServiceUnavailable());

		verify(scrubber, never()).execute(any(SentryEvent.class), any(Hint.class));
	}
}
