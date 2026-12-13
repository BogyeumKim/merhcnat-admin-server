package com.korpay.merchant.support.security;

import com.korpay.merchant.support.api.ErrorResponseWriter;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.exception.LogSafe;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.stereotype.Component;

/**
 * 필터 단계(Spring Security)의 실패를 ErrorResponse 로 쓴다: 토큰 없음·무효 401 UNAUTHORIZED,
 * 세션 거부는 JWT 필터가 {@link #reject} 로 남긴 사유(SESSION_EXPIRED·REPLACED·503 STORE_UNAVAILABLE),
 * 권한 없음 403 FORBIDDEN, 방화벽(StrictHttpFirewall) 거부 400.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler, RequestRejectedHandler {

	private static final String REJECTION = SecurityErrorHandler.class.getName() + ".rejection";

	private final ErrorResponseWriter writer;

	/** 인증을 거부한 사유를 남긴다. 보호된 경로라면 이후 401 응답에 이 code 가 쓰인다. */
	public static void reject(HttpServletRequest request, ErrorCode reason) {
		request.setAttribute(REJECTION, reason);
	}

	/** JWT 필터가 세션 저장소(Redis)에 접근하지 못해 인증을 거부했는가 */
	public static boolean isSessionStoreUnavailable(HttpServletRequest request) {
		return request.getAttribute(REJECTION) == CommonErrorCode.SESSION_STORE_UNAVAILABLE;
	}

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
			throws IOException {
		write(request, response, request.getAttribute(REJECTION) instanceof ErrorCode reason ? reason : CommonErrorCode.UNAUTHORIZED);
	}

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
			throws IOException {
		write(request, response, CommonErrorCode.FORBIDDEN);
	}

	/** 방화벽 거부 응답(기본 동작은 HTML 오류 페이지) */
	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response, RequestRejectedException e)
			throws IOException {
		write(request, response, CommonErrorCode.MALFORMED_REQUEST);
	}

	private void write(HttpServletRequest request, HttpServletResponse response, ErrorCode errorCode) throws IOException {
		log.warn("[{}] {}", errorCode.getCode(), LogSafe.target(request));
		request.setAttribute(AuthAuditContext.RESULT, errorCode.getCode());
		writer.write(response, errorCode);
	}
}
