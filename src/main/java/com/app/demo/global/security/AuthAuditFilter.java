package com.app.demo.global.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * 인증 감사 로그: 인증 관련 요청 1건당 결과를 {@code AUTH_AUDIT} 로거에 한 줄로 남긴다.
 * <pre>event=LOGIN result=MFA_REQUIRED status=200 user=mfa**ll att=5c1e0a9b7d22 ip=10.0.0.1 device=3fa2b1c9 integrity=UNVERIFIED</pre>
 * 생체 이벤트는 기록된 경우에만 reason(내부 실패 사유)·key(생체 키 ID 앞 8자)·platform 을 덧붙인다.
 * <pre>event=BIO_VERIFY result=BIOMETRIC_INVALID status=401 ... integrity=- reason=SIGNATURE_INVALID key=9c0d71ab</pre>
 * att(로그인 시도 ID)는 login → otp/send → otp/verify 를 하나로 묶는다({@link AuthAuditContext#loginAttempt}). 요청 단위 추적은
 * 로그 패턴의 traceId 로 한다.
 * 시각은 로그 패턴이 붙인다. 비밀번호·OTP·토큰·연락처·기기 비밀키는 절대 남기지 않는다.
 * 같은 값을 SLF4J key-value(audit.event, audit.result …)로도 실어, 운영 JSON 로그(ECS)에서 각각 검색 가능한 필드가 된다.
 * ECS 표준 필드(event·user 객체)와 이름이 겹치지 않도록 audit. 접두사를 붙인다.
 * Spring Security 필터보다 바깥에서 동작해 401(토큰 없음)까지 기록한다. IP 는 Tomcat RemoteIpValve 가
 * 신뢰하는 프록시(server.tomcat.remoteip.internal-proxies)가 보낸 X-Forwarded-For 만 반영한 값이다.
 * 이벤트는 디코드된 애플리케이션 내부 경로로 찾아 {@code /%61pi/...} 같은 인코딩 경로로 기록을 피할 수 없다.
 */
@Slf4j(topic = "AUTH_AUDIT") // 감사 로그는 전용 로거 이름으로 분리해 별도 파일·수집기로 보낼 수 있게 한다
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AuthAuditFilter extends OncePerRequestFilter {

	private static final Map<String, String> EVENTS = Map.ofEntries(
			Map.entry("POST /api/auth/login", "LOGIN"),
			Map.entry("POST /api/auth/integrity/nonce", "INTEGRITY_NONCE"),
			Map.entry("POST /api/auth/otp/send", "OTP_SEND"),
			Map.entry("POST /api/auth/otp/verify", "OTP_VERIFY"),
			Map.entry("POST /api/auth/password/temp", "PASSWORD_TEMP"),
			Map.entry("POST /api/auth/logout", "LOGOUT"),
			Map.entry("POST /api/auth/biometric/verify", "BIO_VERIFY"),
			Map.entry("PUT /api/users/me/password", "PASSWORD_CHANGE"),
			Map.entry("POST /api/users/me/biometric/challenge", "BIO_ENROLL_CHALLENGE"),
			Map.entry("POST /api/users/me/biometric", "BIO_ENROLL"),
			Map.entry("DELETE /api/users/me/biometric", "BIO_DELETE"),
			Map.entry("POST /api/users/me/step-up", "STEP_UP_START"),
			Map.entry("POST /api/users/me/step-up/otp/send", "STEP_UP_OTP_SEND"),
			Map.entry("POST /api/users/me/step-up/otp/verify", "STEP_UP_OTP_VERIFY"),
			Map.entry("PUT /api/devices/me", "DEVICE_PUSH_UPDATE"));

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return event(request) == null;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		try {
			chain.doFilter(request, response);
		} finally {
			write(auditFields(request, response.getStatus()));
			MDC.remove(AuthAuditContext.ATTEMPT_MDC_KEY); // 스레드 재사용 시 다음 요청으로 새지 않게
		}
	}

	/** 감사 한 줄의 필드(순서 유지). 평문 메시지와 JSON 필드가 같은 값을 쓴다 */
	private static Map<String, Object> auditFields(HttpServletRequest request, int status) {
		Map<String, Object> fields = new LinkedHashMap<>();
		fields.put("event", Objects.toString(event(request), "-"));
		fields.put("result", resultCode(request, status));
		fields.put("status", status);
		fields.put("user", attribute(request, AuthAuditContext.USER));
		fields.put("att", attribute(request, AuthAuditContext.ATTEMPT));
		fields.put("ip", request.getRemoteAddr());
		fields.put("device", attribute(request, AuthAuditContext.DEVICE));
		fields.put("integrity", attribute(request, AuthAuditContext.INTEGRITY));
		putIfRecorded(fields, request, "reason", AuthAuditContext.REASON);
		putIfRecorded(fields, request, "key", AuthAuditContext.KEY);
		putIfRecorded(fields, request, "platform", AuthAuditContext.PLATFORM);
		return fields;
	}

	/** 일부 이벤트에만 있는 필드(생체 실패 사유·키 ID 앞자리·플랫폼)는 기록됐을 때만 붙인다 */
	private static void putIfRecorded(Map<String, Object> fields, HttpServletRequest request, String field, String name) {
		Object value = request.getAttribute(name);
		if (value != null) {
			fields.put(field, value);
		}
	}

	/** 평문 메시지(event=LOGIN result=... ) + 같은 값의 key-value 필드로 한 줄을 남긴다 */
	private static void write(Map<String, Object> fields) {
		LoggingEventBuilder line = log.atInfo();
		StringJoiner message = new StringJoiner(" ");
		for (Map.Entry<String, Object> field : fields.entrySet()) {
			line = line.addKeyValue("audit." + field.getKey(), field.getValue());
			message.add(field.getKey() + "=" + field.getValue());
		}
		line.log(message.toString());
	}

	private static @Nullable String event(HttpServletRequest request) {
		return eventFor(request.getMethod(), UrlPathHelper.defaultInstance.getPathWithinApplication(request));
	}

	/** 메서드·경로의 감사 이벤트 이름. 컨트롤러 경로가 바뀌어 빠지는 일이 없도록 AuthAuditEventCoverageTest 가 대조한다 */
	static @Nullable String eventFor(String method, String path) {
		return EVENTS.get(method + " " + path);
	}

	/** 처리 중 기록된 code. 없으면 200 은 SUCCESS, 그 외는 HTTP status 로 남긴다. */
	private static String resultCode(HttpServletRequest request, int status) {
		Object recorded = request.getAttribute(AuthAuditContext.RESULT);
		if (recorded != null) {
			return recorded.toString();
		}
		return status == HttpServletResponse.SC_OK ? "SUCCESS" : "HTTP_" + status;
	}

	private static String attribute(HttpServletRequest request, String name) {
		return Objects.toString(request.getAttribute(name), "-");
	}
}
