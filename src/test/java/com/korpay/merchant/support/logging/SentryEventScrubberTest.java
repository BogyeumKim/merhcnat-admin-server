package com.korpay.merchant.support.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.User;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** Sentry 로 나가는 이벤트·breadcrumb 의 개인정보 제거와 trace_id 태그 */
class SentryEventScrubberTest {

	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

	private static SentryEventScrubber scrubber(@Nullable String traceId) {
		StaticListableBeanFactory beans = new StaticListableBeanFactory();
		if (traceId != null) {
			Tracer tracer = mock(Tracer.class, RETURNS_DEEP_STUBS);
			Span span = mock(Span.class, RETURNS_DEEP_STUBS);
			when(span.context().traceId()).thenReturn(traceId);
			when(tracer.currentSpan()).thenReturn(span);
			beans.addBean("tracer", tracer);
		}
		ObjectProvider<Tracer> provider = beans.getBeanProvider(Tracer.class);
		return new SentryEventScrubber(provider);
	}

	private static SentryEvent eventWithPersonalData() {
		SentryEvent event = new SentryEvent();
		Request request = new Request();
		request.setMethod("POST");
		request.setUrl("http://api.example/api/auth/otp/verify?phone=01012345678");
		request.setQueryString("phone=01012345678");
		request.setHeaders(Map.of("Authorization", "Bearer secret", "X-Real-IP", "203.0.113.7"));
		request.setCookies("SESSION=secret");
		request.setData("{\"otp\":\"123456\"}");
		request.setEnvs(Map.of("REMOTE_ADDR", "203.0.113.7"));
		event.setRequest(request);
		User user = new User();
		user.setUsername("someone");
		user.setIpAddress("203.0.113.7");
		event.setUser(user);
		event.setServerName("api-pod-1");
		event.getContexts().put("MDC", Map.of("user.id", "someone", "client.ip", "203.0.113.7", "session.id", "abc"));
		event.setTag("user.id", "someone");
		event.setExtra("thread_name", "http-nio-8080-exec-1");
		event.setExtra("client.ip", "203.0.113.7");
		event.setLogger("com.korpay.merchant.support.exception.GlobalExceptionHandler");
		return event;
	}

	private static SentryException exception(String module, String type, String value) {
		SentryException exception = new SentryException();
		exception.setModule(module);
		exception.setType(type);
		exception.setValue(value);
		return exception;
	}

	@Test
	@DisplayName("요청은 메서드·경로만 남기고 헤더·쿠키·쿼리·본문·user·서버 이름·MDC·tags·extra 를 지운다")
	void removesPersonalData() {
		SentryEvent event = scrubber(TRACE_ID).execute(eventWithPersonalData(), new Hint());

		assertThat(event).isNotNull();
		Request request = event.getRequest();
		assertThat(request).isNotNull();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getUrl()).isEqualTo("http://api.example/api/auth/otp/verify");
		assertThat(request.getQueryString()).isNull();
		assertThat(request.getHeaders()).isNull();
		assertThat(request.getCookies()).isNull();
		assertThat(request.getData()).isNull();
		assertThat(request.getEnvs()).isNull();
		assertThat(event.getUser()).isNull();
		assertThat(event.getServerName()).isNull();
		assertThat(event.getContexts().get("MDC")).isNull();
		assertThat(event.getTags()).containsOnlyKeys(SentryEventScrubber.TRACE_ID_TAG);
		assertThat(event.getExtras()).containsOnlyKeys("thread_name");
	}

	@Test
	@DisplayName("tag trace_id = 현재 traceId(소문자 hex 32자)")
	void tagsTraceId() {
		SentryEvent event = scrubber(TRACE_ID).execute(new SentryEvent(), new Hint());

		assertThat(event).isNotNull();
		assertThat(event.getTag(SentryEventScrubber.TRACE_ID_TAG)).isEqualTo(TRACE_ID);
	}

	@Test
	@DisplayName("요청 밖(span 없음)·형식이 다른 값·전부 0 이면 trace_id 를 붙이지 않는다")
	void omitsInvalidTraceId() {
		for (String traceId : new String[] {null, "4BF92F3577B34DA6A3CE929D0E0E4736", "abc", "0".repeat(32), ""}) {
			SentryEvent event = scrubber(traceId).execute(new SentryEvent(), new Hint());

			assertThat(event).isNotNull();
			assertThat(event.getTag(SentryEventScrubber.TRACE_ID_TAG)).as("traceId=%s", traceId).isNull();
		}
	}

	@Test
	@DisplayName("예외 사슬에 DB 예외가 있으면 모든 예외 메시지를 지우고(타입은 남김) 외부 로거의 메시지도 지운다")
	void removesMessagesOfPersistenceExceptions() {
		SentryEvent event = new SentryEvent();
		event.setExceptions(List.of(
				exception("java.sql", "SQLIntegrityConstraintViolationException", "Duplicate entry 'someone' for key"),
				exception("java.lang", "RuntimeException", "java.sql.SQLException: Duplicate entry 'someone'")));
		Message message = new Message();
		message.setFormatted("Servlet.service() threw exception [Duplicate entry 'someone']");
		event.setMessage(message);
		event.setLogger("org.apache.catalina.core.ContainerBase");

		SentryEvent scrubbed = scrubber(null).execute(event, new Hint());

		assertThat(scrubbed).isNotNull();
		assertThat(scrubbed.getExceptions()).extracting(SentryException::getValue).containsOnlyNulls();
		assertThat(scrubbed.getExceptions()).extracting(SentryException::getType)
				.containsExactly("SQLIntegrityConstraintViolationException", "RuntimeException");
		assertThat(scrubbed.getMessage()).isNotNull();
		assertThat(scrubbed.getMessage().getFormatted()).doesNotContain("someone");
	}

	@Test
	@DisplayName("우리 로거의 메시지(오류 코드·경로)는 DB 예외여도 남기고, DB 예외가 없으면 예외 메시지도 그대로 둔다")
	void keepsSafeMessages() {
		SentryEvent dbEvent = new SentryEvent();
		dbEvent.setExceptions(List.of(exception("org.springframework.dao", "DataIntegrityViolationException", "Duplicate entry")));
		Message message = new Message();
		message.setFormatted("[INTERNAL_ERROR] POST /api/auth/login");
		dbEvent.setMessage(message);
		dbEvent.setLogger("com.korpay.merchant.support.exception.GlobalExceptionHandler");
		SentryEvent plain = new SentryEvent();
		plain.setExceptions(List.of(exception("java.lang", "IllegalStateException", "state broken")));

		SentryEvent scrubbedDb = scrubber(null).execute(dbEvent, new Hint());
		SentryEvent scrubbedPlain = scrubber(null).execute(plain, new Hint());

		assertThat(scrubbedDb).isNotNull();
		assertThat(scrubbedDb.getMessage()).isNotNull();
		assertThat(scrubbedDb.getMessage().getFormatted()).isEqualTo("[INTERNAL_ERROR] POST /api/auth/login");
		assertThat(scrubbedPlain).isNotNull();
		assertThat(scrubbedPlain.getExceptions()).extracting(SentryException::getValue).containsExactly("state broken");
	}

	@Test
	@DisplayName("breadcrumb: 감사·Logbook·로컬 OTP 로거는 버리고 나머지는 둔다")
	void dropsPersonalDataBreadcrumbs() {
		SentryBreadcrumbFilter filter = new SentryBreadcrumbFilter();
		for (String logger : new String[] {"AUTH_AUDIT", "org.zalando.logbook.Logbook",
				"com.korpay.merchant.auth.infrastructure.otp.LoggingOtpSender"}) {
			Breadcrumb breadcrumb = new Breadcrumb();
			breadcrumb.setCategory(logger);
			assertThat(filter.execute(breadcrumb, new Hint())).as(logger).isNull();
		}
		Breadcrumb kept = new Breadcrumb();
		kept.setCategory("com.korpay.merchant.auth.api.AuthController");
		assertThat(filter.execute(kept, new Hint())).isSameAs(kept);
		Breadcrumb http = Breadcrumb.http("/api/auth/login", "POST");
		assertThat(filter.execute(http, new Hint())).isSameAs(http);
	}
}
