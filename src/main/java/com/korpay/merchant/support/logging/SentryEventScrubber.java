package com.korpay.merchant.support.logging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Sentry 로 나가기 직전(beforeSend, 모든 이벤트 처리기 다음)의 마지막 정리. 서버 오류 알림만 보내고 개인정보는 싣지 않는다
 * (사용자 결정 2026-12-13, SENTRY_DSN 이 없으면 Sentry 자체가 꺼져 이 클래스는 쓰이지 않는다).
 * <ul>
 *   <li>tag {@code trace_id} = 이 요청의 traceId(X-Request-Id·로그 traceId 와 같은 값, 소문자 hex 32자). 요청 밖이면 붙이지 않는다.</li>
 *   <li>요청은 메서드와 경로만 남긴다(헤더·쿠키·쿼리스트링·본문·환경 값 제거).</li>
 *   <li>user·서버 이름·tags·extra(thread_name 외)·MDC 문맥(user.id·client.ip·session.id·device.id·loginAttempt 등)을 지운다.</li>
 *   <li>예외 사슬에 DB·Redis·JSON 라이브러리 예외가 있으면 모든 예외 메시지를 지운다(타입·스택은 남김). 드라이버·ORM 메시지는
 *   SQL 바인딩 값(예: Duplicate entry '아이디'), Redis 메시지는 키({auth:session}:아이디), JSON 메시지는 입력 원문을 담을 수 있고,
 *   감싼 예외의 메시지에도 원인 메시지가 그대로 들어가기 때문이다. 이때 로그 메시지도 우리 코드가 쓴 것(경로·오류 코드만)이 아니면 지운다.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class SentryEventScrubber implements SentryOptions.BeforeSendCallback {

	public static final String TRACE_ID_TAG = "trace_id";

	private static final Pattern TRACE_ID = Pattern.compile("[0-9a-f]{32}");
	private static final String ZERO_TRACE_ID = "0".repeat(32);
	private static final String THREAD_NAME_EXTRA = "thread_name";
	private static final String MDC_CONTEXT = "MDC";
	private static final String OWN_LOGGER_PREFIX = "com.korpay.merchant.";
	private static final String REMOVED_MESSAGE = "(message removed)";

	/** 메시지에 입력값·키·SQL 값이 섞일 수 있는 라이브러리 예외의 패키지 */
	private static final List<String> SENSITIVE_EXCEPTION_PACKAGES = List.of(
			"java.sql", "org.springframework.dao", "org.springframework.jdbc", "org.springframework.data.redis",
			"org.apache.ibatis", "org.mybatis", "com.baomidou", "com.mysql", "io.lettuce", "redis.",
			"tools.jackson", "com.fasterxml.jackson");

	private final ObjectProvider<Tracer> tracer;

	@Override
	public @Nullable SentryEvent execute(SentryEvent event, Hint hint) {
		event.setUser(null);
		event.setServerName(null);
		event.setRequest(methodAndPathOnly(event.getRequest()));
		event.getContexts().remove(MDC_CONTEXT);
		keepOnlyThreadName(event);
		event.setTags(traceTag());
		if (hasSensitiveException(event)) {
			removeExceptionMessages(event);
		}
		return event;
	}

	private static @Nullable Request methodAndPathOnly(@Nullable Request original) {
		if (original == null) {
			return null;
		}
		Request request = new Request();
		request.setMethod(original.getMethod());
		String url = original.getUrl();
		if (url != null) {
			int query = url.indexOf('?');
			request.setUrl(query < 0 ? url : url.substring(0, query));
		}
		return request;
	}

	private static void keepOnlyThreadName(SentryEvent event) {
		Object threadName = event.getExtra(THREAD_NAME_EXTRA);
		event.setExtras(new HashMap<>());
		if (threadName != null) {
			event.setExtra(THREAD_NAME_EXTRA, threadName);
		}
	}

	private Map<String, String> traceTag() {
		Map<String, String> tags = new HashMap<>();
		String traceId = currentTraceId();
		if (traceId != null) {
			tags.put(TRACE_ID_TAG, traceId);
		}
		return tags;
	}

	private @Nullable String currentTraceId() {
		Tracer current = tracer.getIfAvailable();
		Span span = current == null ? null : current.currentSpan();
		if (span == null) {
			return null;
		}
		String traceId = span.context().traceId();
		return TRACE_ID.matcher(traceId).matches() && !ZERO_TRACE_ID.equals(traceId) ? traceId : null;
	}

	private static boolean hasSensitiveException(SentryEvent event) {
		List<SentryException> exceptions = event.getExceptions();
		return exceptions != null && exceptions.stream().anyMatch(SentryEventScrubber::isSensitive);
	}

	private static boolean isSensitive(SentryException exception) {
		String module = exception.getModule();
		String type = exception.getType();
		String qualified = (module == null ? "" : module + ".") + (type == null ? "" : type);
		return SENSITIVE_EXCEPTION_PACKAGES.stream().anyMatch(qualified::startsWith);
	}

	private static void removeExceptionMessages(SentryEvent event) {
		List<SentryException> exceptions = event.getExceptions();
		if (exceptions != null) {
			exceptions.forEach(e -> e.setValue(null));
		}
		Message message = event.getMessage();
		String logger = event.getLogger();
		if (message != null && (logger == null || !logger.startsWith(OWN_LOGGER_PREFIX))) {
			Message removed = new Message();
			removed.setFormatted(REMOVED_MESSAGE);
			event.setMessage(removed);
		}
	}
}
