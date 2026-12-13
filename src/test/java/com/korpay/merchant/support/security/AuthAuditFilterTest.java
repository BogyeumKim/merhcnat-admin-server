package com.korpay.merchant.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.korpay.merchant.auth.domain.model.BiometricKey;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 감사 로그의 로그인 시도 ID(att): jti 해시 앞 12자, 한 요청에서는 처음 값 유지, 원문 jti 미노출, 요청 끝 MDC 정리 */
class AuthAuditFilterTest {

	private static final String MFA_JTI = "0b8f6c2e-mfa-challenge-jti";
	private static final String PWC_JTI = "7d1a9e40-password-change-jti";

	private final AuthAuditFilter filter = new AuthAuditFilter();
	private final ListAppender<ILoggingEvent> audit = new ListAppender<>();
	/** 감사 로거를 붙잡아 출력 줄을 검사한다(로그를 쓰는 로거가 아니라 Logback 컨텍스트에서 꺼낸 검사 대상) */
	private final Logger auditLogger = ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger("AUTH_AUDIT");

	@BeforeEach
	void attachAppender() {
		audit.start();
		auditLogger.addAppender(audit);
	}

	@AfterEach
	void detachAppender() {
		auditLogger.detachAppender(audit);
		RequestContextHolder.resetRequestAttributes();
		MDC.clear();
	}

	@Test
	@DisplayName("att 는 jti 의 SHA-256 앞 12자이고, 감사 한 줄(평문·key-value)에 들어가며 원문 jti 는 남지 않는다")
	void attemptIsHashPrefixAndLogged() throws Exception {
		MockHttpServletRequest request = otpVerifyRequest();

		filter.doFilter(request, new MockHttpServletResponse(), chain(() -> AuthAuditContext.loginAttempt(MFA_JTI)));

		String expected = Sha256.hex(MFA_JTI).substring(0, 12);
		assertThat(request.getAttribute(AuthAuditContext.ATTEMPT)).isEqualTo(expected);
		ILoggingEvent line = audit.list.getFirst();
		assertThat(line.getFormattedMessage()).contains("att=" + expected).doesNotContain(MFA_JTI);
		assertThat(line.getKeyValuePairs()).anySatisfy(kv -> {
			assertThat(kv.key).isEqualTo("audit.att");
			assertThat(kv.value).isEqualTo(expected);
		});
	}

	@Test
	@DisplayName("같은 jti 는 같은 att (login → otp/send → otp/verify 를 하나로 묶는다)")
	void sameJtiSameAttempt() throws Exception {
		MockHttpServletRequest first = otpVerifyRequest();
		filter.doFilter(first, new MockHttpServletResponse(), chain(() -> AuthAuditContext.loginAttempt(MFA_JTI)));
		MockHttpServletRequest second = otpVerifyRequest();
		filter.doFilter(second, new MockHttpServletResponse(), chain(() -> AuthAuditContext.loginAttempt(MFA_JTI)));

		assertThat(second.getAttribute(AuthAuditContext.ATTEMPT)).isEqualTo(first.getAttribute(AuthAuditContext.ATTEMPT));
	}

	@Test
	@DisplayName("한 요청에서는 처음 기록한 att 를 유지한다(otp/verify 가 비밀번호 변경 챌린지를 새로 발급해도 MFA 의 att)")
	void firstAttemptWinsWithinRequest() throws Exception {
		MockHttpServletRequest request = otpVerifyRequest();

		filter.doFilter(request, new MockHttpServletResponse(), chain(() -> {
			AuthAuditContext.loginAttempt(MFA_JTI);
			AuthAuditContext.loginAttempt(PWC_JTI);
		}));

		assertThat(request.getAttribute(AuthAuditContext.ATTEMPT)).isEqualTo(Sha256.hex(MFA_JTI).substring(0, 12));
	}

	@Test
	@DisplayName("요청 처리 중에는 MDC(loginAttempt)에 att 가 있고, 요청이 끝나면 지워진다")
	void mdcIsSetDuringRequestAndClearedAfter() throws Exception {
		String[] seen = new String[1];

		filter.doFilter(otpVerifyRequest(), new MockHttpServletResponse(), chain(() -> {
			AuthAuditContext.loginAttempt(MFA_JTI);
			seen[0] = MDC.get(AuthAuditContext.ATTEMPT_MDC_KEY);
		}));

		assertThat(seen[0]).isEqualTo(Sha256.hex(MFA_JTI).substring(0, 12));
		assertThat(MDC.get(AuthAuditContext.ATTEMPT_MDC_KEY)).isNull();
	}

	@Test
	@DisplayName("챌린지를 거치지 않은 요청은 att=- 로 남는다")
	void noChallengeMeansDash() throws Exception {
		filter.doFilter(otpVerifyRequest(), new MockHttpServletResponse(), chain(() -> { }));

		assertThat(audit.list.getFirst().getFormattedMessage()).contains("att=-");
	}

	@Test
	@DisplayName("생체 실패 사유·키 ID 앞 8자·플랫폼은 기록됐을 때만 평문·key-value 로 붙는다")
	void biometricFieldsOnlyWhenRecorded() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/users/me/biometric");
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
		String keyId = "9c0d71ab" + "e".repeat(56);

		filter.doFilter(request, new MockHttpServletResponse(), chain(() -> {
			AuthAuditContext.biometricKey(BiometricKey.shortId(keyId), "ANDROID");
			AuthAuditContext.reason("SIGNATURE_INVALID");
		}));
		filter.doFilter(otpVerifyRequest(), new MockHttpServletResponse(), chain(() -> { }));

		ILoggingEvent bio = audit.list.getFirst();
		assertThat(bio.getFormattedMessage()).contains("event=BIO_ENROLL", "reason=SIGNATURE_INVALID", "key=9c0d71ab ", "platform=ANDROID")
				.doesNotContain(keyId);
		assertThat(bio.getKeyValuePairs()).anySatisfy(kv -> {
			assertThat(kv.key).isEqualTo("audit.reason");
			assertThat(kv.value).isEqualTo("SIGNATURE_INVALID");
		});
		assertThat(audit.list.get(1).getFormattedMessage()).doesNotContain("reason=", "key=", "platform=");
	}

	/** 감사 대상 경로(otp/verify) 요청 + 요청 속성 바인딩(실제 서버에서는 DispatcherServlet·RequestContextFilter 가 한다) */
	private static MockHttpServletRequest otpVerifyRequest() {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/otp/verify");
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
		return request;
	}

	private static FilterChain chain(Runnable handler) {
		return (_, _) -> handler.run();
	}
}
