package com.korpay.merchant.support.web;

import com.korpay.merchant.support.api.ErrorResponseWriter;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.LogSafe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 이 서버의 HTTP 메서드는 GET·POST·DELETE 만(사용자 결정 2026-12-10). 그 외(PUT·PATCH·HEAD·OPTIONS 등)는
 * 인증·로그(Logbook)·본문 읽기보다 먼저 405 METHOD_NOT_ALLOWED + Allow 헤더로 돌려보낸다. 요청 로그 문맥(traceId·IP) 바로 다음에 실행된다.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3) // trace 시작·요청 로그 문맥(RequestLogContextFilter) 다음, 그 밖의 모든 필터보다 앞
@RequiredArgsConstructor
public class HttpMethodFilter extends OncePerRequestFilter {

	private static final Set<String> ALLOWED = Set.of("GET", "POST", "DELETE");
	private static final String ALLOW_HEADER = "GET, POST, DELETE";

	private final ErrorResponseWriter writer;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (ALLOWED.contains(request.getMethod())) {
			chain.doFilter(request, response);
			return;
		}
		log.warn("[{}] {}", CommonErrorCode.METHOD_NOT_ALLOWED.getCode(), LogSafe.target(request));
		response.setHeader(HttpHeaders.ALLOW, ALLOW_HEADER);
		writer.write(response, CommonErrorCode.METHOD_NOT_ALLOWED);
	}
}
