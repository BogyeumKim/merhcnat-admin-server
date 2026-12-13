package com.korpay.merchant.payment.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.support.security.UserRole;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserEntity;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 결제 요청 샘플 API: 성공 모양, 범위·기능 재검증, 입력 검증(필드별 오류), 미인증.
 * 로컬 DB 에 임시 사용자(zz_payment_api_*)와 가맹점(ZP*)을 만들고 끝나면 지운다.
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
class PaymentRequestApiTest {

	private static final String MID_USER = "zz_payment_api_mid";
	private static final String KAKAO_USER = "zz_payment_api_kakao";
	private static final String SMS_MERCHANT = "ZP00000001";   // payment_type 3: SMS available, 카카오 notApplicable
	private static final String KAKAO_MERCHANT = "ZP00000002"; // payment_type 4: 카카오 available

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	@Autowired
	UserMapper users;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		cleanUp();
		insertMerchant(SMS_MERCHANT, 3);
		insertMerchant(KAKAO_MERCHANT, 4);
		insertUser(MID_USER, SMS_MERCHANT);
		insertUser(KAKAO_USER, KAKAO_MERCHANT);
	}

	@AfterEach
	void cleanUp() {
		for (String user : List.of(MID_USER, KAKAO_USER)) {
			users.deleteById(user);
			sessions.delete(user);
		}
		jdbc.update("DELETE FROM merchant WHERE merchant_id LIKE 'ZP%'");
	}

	@Test
	@DisplayName("SMS·카카오 발송 성공: 200 {id(UUID), sentAt(ISO-8601 + 오프셋)}")
	void sendSuccess() throws Exception {
		String body = send(MID_USER, request("sms", SMS_MERCHANT, "  아메리카노 2잔  ", "1000", "홍길동", "01012345678"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").isString())
				.andExpect(jsonPath("$.sentAt").isString())
				.andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(body, "$.id");
		String sentAt = JsonPath.read(body, "$.sentAt");
		assertThat(UUID.fromString(id)).isNotNull();
		assertThat(OffsetDateTime.parse(sentAt)).isNotNull();

		send(KAKAO_USER, request("kakao", KAKAO_MERCHANT, "케이크", "9999999999", "김고객", "0161234567"))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("범위 밖 가맹점 400 MERCHANT_NOT_FOUND, 경로 기능이 available 아님 400 MERCHANT_FEATURE_UNAVAILABLE")
	void merchantChecks() throws Exception {
		send(MID_USER, request("sms", KAKAO_MERCHANT, "상품", "1000", "홍길동", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MERCHANT_NOT_FOUND"));
		send(MID_USER, request("kakao", SMS_MERCHANT, "상품", "1000", "홍길동", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MERCHANT_FEATURE_UNAVAILABLE"));
	}

	@Test
	@DisplayName("오류 응답 예시(웹 계약 고정): 길이 초과·URL·전화 형식은 400 BAD_REQUEST + 필드별 fieldErrors")
	void validationExamples() throws Exception {
		send(MID_USER, request("sms", SMS_MERCHANT, "가".repeat(41), "1000", "홍길동", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(content().json(problem("productName", "상품명은 40자 이하로 입력해 주세요"), JsonCompareMode.STRICT));
		send(MID_USER, request("sms", SMS_MERCHANT, "할인 https://evil.example", "1000", "홍길동", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(content().json(problem("productName", "상품명에 링크(URL)나 특수 제어 문자를 넣을 수 없습니다"), JsonCompareMode.STRICT));
		send(MID_USER, request("sms", SMS_MERCHANT, "상품", "1000", "홍길동", "010-1234-5678"))
				.andExpect(status().isBadRequest())
				.andExpect(content().json(problem("customerPhone", "휴대전화 번호 형식이 올바르지 않습니다"), JsonCompareMode.STRICT));
	}

	@Test
	@DisplayName("자유 문구 거절: www.·도메인·전각 점 우회·제어문자·폭 없는 공백, 이름 길이")
	void freeTextRejected() throws Exception {
		List<String> productNames = List.of("www.shop", "bit.ly/abc 할인", "kakao．com", "줄\\n바꿈", "폭\\u200B없음", "a\\u202Eb");
		for (String name : productNames) {
			send(MID_USER, request("sms", SMS_MERCHANT, name, "1000", "홍길동", "01012345678"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.data.fieldErrors[0].field").value("productName"));
		}
		send(MID_USER, request("sms", SMS_MERCHANT, "상품", "1000", "가".repeat(21), "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.fieldErrors[0].field").value("customerName"));
		send(MID_USER, request("sms", SMS_MERCHANT, "상품", "1000", "  ", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.fieldErrors[0].field").value("customerName"));
		// 흔한 상품명(점·숫자·괄호)은 통과
		send(MID_USER, request("sms", SMS_MERCHANT, "Vol.2 원두 1.5kg (A/B)", "1000", "John Smith", "01012345678"))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("금액·전화·발송 방법: 0·100억·소수 400, 011 7자리 통과, 010 7자리·02 번호 400, 발송 방법 없음·모르는 값 400")
	void amountPhoneChannel() throws Exception {
		for (String amount : List.of("0", "10000000000", "-1")) {
			send(MID_USER, request("sms", SMS_MERCHANT, "상품", amount, "홍길동", "01012345678"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.data.fieldErrors[0].field").value("amount"));
		}
		send(MID_USER, request("sms", SMS_MERCHANT, "상품", "1.5", "홍길동", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
		send(MID_USER, request("sms", SMS_MERCHANT, "상품", "1", "홍길동", "0111234567"))
				.andExpect(status().isOk());
		for (String phone : List.of("0101234567", "0212345678", "01012345678 ")) {
			send(MID_USER, request("sms", SMS_MERCHANT, "상품", "1000", "홍길동", phone))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.data.fieldErrors[0].field").value("customerPhone"));
		}
		send(MID_USER, "{\"merchantId\":\"" + SMS_MERCHANT + "\",\"productName\":\"상품\",\"amount\":1000,"
				+ "\"customerName\":\"홍길동\",\"customerPhone\":\"01012345678\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.fieldErrors[0].field").value("channel"));
		send(MID_USER, request("email", SMS_MERCHANT, "상품", "1000", "홍길동", "01012345678"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
	}

	@Test
	@DisplayName("미인증 401")
	void unauthenticated() throws Exception {
		mvc.perform(post("/api/payment-requests").contentType(MediaType.APPLICATION_JSON)
						.header("X-App-Version", "9.9.9").header("X-App-Platform", "android")
						.content(request("sms", SMS_MERCHANT, "상품", "1000", "홍길동", "01012345678")))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private ResultActions send(String userId, String json) throws Exception {
		return mvc.perform(auth(post("/api/payment-requests"), userId).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/** 문자열 값은 JSON 이스케이프 없이 그대로 넣는다(테스트 입력은 따옴표·역슬래시를 직접 쓴다) */
	private static String request(String channel, String merchantId, String productName, String amount, String customerName,
			String customerPhone) {
		return """
				{"channel":"%s","merchantId":"%s","productName":"%s","amount":%s,"customerName":"%s","customerPhone":"%s"}"""
				.formatted(channel, merchantId, productName, amount, customerName, customerPhone);
	}

	private static String problem(String field, String reason) {
		return """
				{"type":"about:blank","title":"Bad Request","status":400,"detail":"요청 값이 올바르지 않습니다.","code":"BAD_REQUEST",
				 "data":{"fieldErrors":[{"field":"%s","reason":"%s"}]}}""".formatted(field, reason);
	}

	private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String userId) {
		AccessToken token = tokens.createAccessToken(userId, UserRole.MID.getCode(), "payment-api-device", Instant.now());
		sessions.save(userId, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return request.header("Authorization", "Bearer " + token.getValue())
				.header("X-App-Version", "9.9.9")
				.header("X-App-Platform", "android");
	}

	private void insertUser(String userId, String mid) {
		users.insert(UserEntity.with().userId(userId).userType(UserRole.MID.getCode()).mid(mid).create());
	}

	private void insertMerchant(String id, int paymentType) {
		jdbc.update("INSERT INTO merchant (merchant_id, merchant_name, gid, vid, l1_vid, company_number, sms_flg, keyin_flg, use_flg,"
				+ " payment_type) VALUES (?, ?, 'ZPG1', 'ZPL1', 'ZPL1', 'ZP00000001', 0, 0, 0, ?)", id, "테스트" + id, paymentType);
	}
}
