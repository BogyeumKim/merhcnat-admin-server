package com.korpay.merchant.support.logging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청 로그 문맥: 접속 IP 를 MDC 에 넣고, 이 요청의 traceId 를 응답 헤더 {@code X-Request-Id} 로 돌려준다
 * (앱이 오류를 Sentry 등에 보낼 때 함께 실어 서버 로그의 같은 요청을 찾는다). 로그 줄의 traceId 와 같은 값이다.
 * <p>
 * 순서: Boot 의 HTTP 관찰 필터(trace 시작, HIGHEST_PRECEDENCE + 1) 바로 다음, 메서드 필터(405)·본문 상한(413)·점검(503)·
 * 인증·Logbook 보다 앞이다. 그래서 그 필터들이 쓰는 오류 응답과 로그 줄에도 헤더·IP 가 붙고, Logbook 응답 줄(안쪽에서 기록)까지
 * 끝난 뒤 여기서 MDC 를 지운다. 인증 후 값(user.id 등)은 {@link RequestLogContext#authenticated} 가 넣는다.
 */
@Component
@Order(RequestLogContextFilter.ORDER)
@RequiredArgsConstructor
public class RequestLogContextFilter extends OncePerRequestFilter {

	/** HTTP 관찰 필터(Ordered.HIGHEST_PRECEDENCE + 1) 다음 */
	public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 2;

	public static final String REQUEST_ID_HEADER = "X-Request-Id";

	private final ObjectProvider<Tracer> tracer;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String traceId = currentTraceId();
		if (traceId != null) {
			response.setHeader(REQUEST_ID_HEADER, traceId);
		}
		RequestLogContext.start(request.getRemoteAddr());
		try {
			chain.doFilter(request, response);
		} finally {
			RequestLogContext.clear();
		}
	}

	private @Nullable String currentTraceId() {
		Tracer current = tracer.getIfAvailable();
		Span span = current == null ? null : current.currentSpan();
		if (span == null) {
			return null;
		}
		String traceId = span.context().traceId();
		return traceId.isEmpty() ? null : traceId;
	}
}
