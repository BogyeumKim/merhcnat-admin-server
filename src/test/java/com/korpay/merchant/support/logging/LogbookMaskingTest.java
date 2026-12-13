package com.korpay.merchant.support.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.korpay.merchant.auth.application.DeviceIntegrityService;
import com.korpay.merchant.auth.application.IntegrityNonce;
import com.korpay.merchant.auth.application.LoginService;
import com.korpay.merchant.auth.application.PasswordService;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.support.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Logbook 운영 정책: 2xx 는 본문 없이 메타데이터만, 4xx/5xx 는 본문까지 남기되 비밀번호·기기 비밀키·토큰 값은 가리고 키 이름만 남긴다.
 * (로컬 프로필은 모든 본문을 남기므로 운영 기본값 strategy 를 여기서 다시 지정한다)
 */
@ActiveProfiles("local") // DB·Redis 접속 정보와 테스트용 비밀 값은 application-local.yaml 에 있다
@SpringBootTest(properties = "logbook.strategy=body-only-if-status-at-least")
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class LogbookMaskingTest {

	private static final String LOGIN_BODY = """
			{"userId":"logbook_test","password":"Plain1234!","deviceSecret":"secret-value-xyz",
			 "device":{"deviceId":"logbook-device","platform":"IOS",
			 "integrity":{"token":"integrity-token-xyz","nonce":"integrity-nonce-xyz"}}}
			""";

	@Autowired
	MockMvc mvc;

	@MockitoBean
	LoginService loginService;

	@MockitoBean
	PasswordService passwordService;

	@MockitoBean
	DeviceIntegrityService integrityService;

	@Test
	@DisplayName("실패(4xx) 요청은 본문을 남기되 password·deviceSecret·무결성 token·nonce 는 원문 대신 **** 로 남는다")
	void masksSensitiveBodyFields(CapturedOutput output) throws Exception {
		given(loginService.login(any())).willThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY));

		String logs = output.getAll();
		assertThat(logs).contains("logbook_test");
		assertThat(logs).doesNotContain("Plain1234!");
		assertThat(logs).doesNotContain("secret-value-xyz");
		assertThat(logs).doesNotContain("integrity-token-xyz");
		assertThat(logs).doesNotContain("integrity-nonce-xyz");
		assertThat(logs).doesNotContain("logbook-device");
		assertThat(logs).contains("****");
	}

	@Test
	@DisplayName("JSON 문법이 깨진 본문이어도 비밀번호 원문은 로그에 남지 않는다")
	void brokenJsonBodyDoesNotLeakPassword(CapturedOutput output) throws Exception {
		String broken = "{\"userId\":\"logbook_test\",\"password\":\"Broken1234!\",";
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(broken));

		assertThat(output.getAll()).doesNotContain("Broken1234!");
	}

	@Test
	@DisplayName("JSON 이 아닌 Content-Type 본문이어도 비밀번호 원문은 로그에 남지 않는다")
	void nonJsonBodyDoesNotLeakPassword(CapturedOutput output) throws Exception {
		mvc.perform(post("/api/auth/login").contentType(MediaType.TEXT_PLAIN).content("password=Text1234!"));
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_FORM_URLENCODED).content("password=Form1234!"));

		assertThat(output.getAll()).doesNotContain("Text1234!").doesNotContain("Form1234!");
	}

	@Test
	@DisplayName("성공(2xx) 요청은 메서드·경로·status 만 남기고 요청·응답 본문은 남기지 않는다")
	void successBodyIsNotLogged(CapturedOutput output) throws Exception {
		given(integrityService.issueNonce(anyString())).willReturn(IntegrityNonce.of("nonce-for-2xx", 300));

		mvc.perform(post("/api/auth/integrity/nonce").contentType(MediaType.APPLICATION_JSON)
				.content("{\"deviceId\":\"device-for-2xx\"}"));

		String logs = output.getAll();
		assertThat(logs).contains("/api/auth/integrity/nonce");
		assertThat(logs).doesNotContain("expiresInSeconds").doesNotContain("deviceId");
	}

	@Test
	@DisplayName("App Attest 키 등록이 실패(4xx)해도 기기 ID·키 ID·nonce·attestation 원문은 로그(본문·감사)에 남지 않는다")
	void attestFailureMasksDeviceAndKey(CapturedOutput output) throws Exception {
		given(integrityService.attest(any())).willThrow(new BusinessException(AuthErrorCode.DEVICE_INSECURE));

		mvc.perform(post("/api/auth/integrity/attest").contentType(MediaType.APPLICATION_JSON).content("""
				{"deviceId":"attest-device-raw","keyId":"attest-key-raw","nonce":"attest-nonce-raw","attestation":"attest-object-raw"}
				"""));

		String logs = output.getAll();
		assertThat(logs).contains("event=INTEGRITY_ATTEST").contains("DEVICE_INSECURE");
		assertThat(logs).doesNotContain("attest-device-raw").doesNotContain("attest-key-raw")
				.doesNotContain("attest-nonce-raw").doesNotContain("attest-object-raw");
	}
}
