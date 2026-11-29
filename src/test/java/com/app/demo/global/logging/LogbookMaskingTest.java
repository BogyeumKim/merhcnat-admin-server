package com.app.demo.global.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.demo.auth.application.LoginService;
import com.app.demo.auth.application.PasswordService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

/** Logbook 요청 로그는 비밀번호·기기 비밀키·토큰 값을 가리고 키 이름만 남긴다. */
@ActiveProfiles("local") // DB·Redis 접속 정보와 테스트용 비밀 값은 application-local.yaml 에 있다
@SpringBootTest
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

	@Test
	@DisplayName("요청 본문의 password·deviceSecret·무결성 token·nonce 는 로그에 원문 대신 **** 로 남는다")
	void masksSensitiveBodyFields(CapturedOutput output) throws Exception {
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
}
