package com.app.demo.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.BiometricSigningClaims;
import com.app.demo.auth.domain.BiometricTestKeys;
import com.app.demo.auth.domain.Session;
import com.app.demo.auth.domain.SessionStore;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.global.security.Sha256;
import com.app.demo.global.security.UserRole;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.infrastructure.persistence.UserEntity;
import com.app.demo.user.infrastructure.persistence.UserMapper;
import com.jayway.jsonpath.JsonPath;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.MockMvc;

/** 생체 로그인 API 전체 흐름(로컬 DB·Redis): 등록 챌린지 → 등록 → 로그인 챌린지 → 로그인 → 해제. 임시 사용자는 끝나면 삭제한다 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class BiometricApiTest {

	private static final String USER = "zz_bio_api_test";
	private static final String DEVICE_ID = "zz-bio-api-device";
	private static final String DEVICE_SECRET = "zz-bio-api-secret";

	@Autowired
	MockMvc mvc;

	@Autowired
	TokenProvider tokens;

	@Autowired
	SessionStore sessions;

	@Autowired
	UserMapper userMapper;

	@Autowired
	UserInfoRepository infos;

	@Autowired
	Clock clock;

	private final KeyPair pair = BiometricTestKeys.p256();

	@BeforeEach
	void setUp() {
		userMapper.deleteById(USER);
		UserEntity user = new UserEntity();
		user.setUserId(USER);
		user.setLoginType(1);
		user.setUserType(UserRole.MID.getCode());
		user.setUseType(0);
		user.setPasswordFailCount(0);
		user.setLastChangePw(LocalDateTime.now(clock));
		userMapper.insert(user);
		infos.findOrCreate(USER);
		infos.registerDevice(USER, DeviceInfo.of(DEVICE_ID, "ANDROID", null, null, null), Sha256.hex(DEVICE_SECRET));
	}

	@AfterEach
	void tearDown() {
		sessions.delete(USER);
		userMapper.deleteById(USER);
	}

	@Test
	@DisplayName("등록 → 생체 로그인 200 SUCCESS(biometricEnrolled=true, 실패 횟수 0) → 해제 후 같은 기기의 생체 로그인은 401 BIOMETRIC_INVALID")
	void enrollLoginDelete(CapturedOutput output) throws Exception {
		String bearer = bearer();

		String enrollChallenge = mvc.perform(post("/api/users/me/biometric/challenge").header("Authorization", bearer))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String enrollBody = """
				{"challengeId":"%s","publicKey":"%s","jws":"%s","deviceSecret":"%s","platform":"android"}"""
				.formatted(JsonPath.read(enrollChallenge, "$.challengeId"), BiometricTestKeys.publicKey(pair),
						BiometricTestKeys.jws(pair, claims(enrollChallenge), clock.instant()), DEVICE_SECRET);
		mvc.perform(post("/api/users/me/biometric").header("Authorization", bearer)
						.contentType(MediaType.APPLICATION_JSON).content(enrollBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enrolled").value(true))
				.andExpect(jsonPath("$.keyId").isString());

		mvc.perform(post("/api/auth/biometric/login").contentType(MediaType.APPLICATION_JSON).content(signedLogin(DEVICE_ID, DEVICE_SECRET)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.step").value("SUCCESS"))
				.andExpect(jsonPath("$.accessToken").isString())
				.andExpect(jsonPath("$.biometricEnrolled").value(true));
		assertThat(userMapper.selectById(USER).getPasswordFailCount()).isZero();

		mvc.perform(delete("/api/users/me/biometric").header("Authorization", bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enrolled").value(false));
		mvc.perform(post("/api/auth/biometric/login").contentType(MediaType.APPLICATION_JSON).content(signedLogin(DEVICE_ID, DEVICE_SECRET)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("BIOMETRIC_INVALID"));

		assertThat(output).contains("event=BIO_ENROLL result=SUCCESS status=200", "event=BIO_LOGIN result=SUCCESS status=200",
				"event=BIO_DELETE", "event=BIO_LOGIN result=BIOMETRIC_INVALID status=401");
		assertThat(output).doesNotContain(DEVICE_SECRET, BiometricTestKeys.publicKey(pair));
	}

	@Test
	@DisplayName("등록되지 않은 기기도 로그인 챌린지는 200 으로 받고(등록 여부 비노출), 로그인은 401 BIOMETRIC_INVALID")
	void unknownDeviceLooksSame() throws Exception {
		mvc.perform(post("/api/auth/biometric/login").contentType(MediaType.APPLICATION_JSON)
						.content(signedLogin("zz-bio-unknown-device", "whatever")))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("BIOMETRIC_INVALID"));
	}

	@Test
	@DisplayName("챌린지 응답은 {challengeId, expiresInSeconds, claims{nonce=challengeId, aud, azp, purpose, dih}} (payload 없음)")
	void challengeResponseShape() throws Exception {
		String body = mvc.perform(post("/api/auth/biometric/challenge").contentType(MediaType.APPLICATION_JSON)
						.content("{\"device\":{\"deviceId\":\"%s\",\"platform\":\"ANDROID\"}}".formatted(DEVICE_ID)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.expiresInSeconds").value(120))
				.andExpect(jsonPath("$.claims.aud").value("demo-api"))
				.andExpect(jsonPath("$.claims.azp").value("app.demo.merchant"))
				.andExpect(jsonPath("$.claims.purpose").value("LOGIN"))
				.andExpect(jsonPath("$.claims.dih").value(Sha256.hex(DEVICE_ID)))
				.andExpect(jsonPath("$.payload").doesNotExist())
				.andReturn().getResponse().getContentAsString();

		String challengeId = JsonPath.read(body, "$.challengeId");
		assertThat((String) JsonPath.read(body, "$.claims.nonce")).isEqualTo(challengeId);
	}

	@Test
	@DisplayName("등록 API 는 Bearer 가 필요하다(401)")
	void enrollRequiresAuth() throws Exception {
		mvc.perform(post("/api/users/me/biometric/challenge")).andExpect(status().isUnauthorized());
	}

	/** 로그인 챌린지를 받아 이 테스트 키로 서명한 로그인 요청 본문 */
	private String signedLogin(String deviceId, String deviceSecret) throws Exception {
		String device = "{\"deviceId\":\"%s\",\"platform\":\"ANDROID\",\"deviceSecret\":\"%s\"}".formatted(deviceId, deviceSecret);
		String challenge = mvc.perform(post("/api/auth/biometric/challenge").contentType(MediaType.APPLICATION_JSON)
						.content("{\"device\":" + device + "}"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return "{\"challengeId\":\"%s\",\"jws\":\"%s\",\"device\":%s}".formatted(JsonPath.read(challenge, "$.challengeId"),
				BiometricTestKeys.jws(pair, claims(challenge), clock.instant()), device);
	}

	/** 챌린지 응답의 claims → 서명할 클레임 */
	private static BiometricSigningClaims claims(String challengeResponse) {
		return new BiometricSigningClaims(JsonPath.read(challengeResponse, "$.claims.nonce"), JsonPath.read(challengeResponse, "$.claims.aud"),
				JsonPath.read(challengeResponse, "$.claims.azp"), JsonPath.read(challengeResponse, "$.claims.purpose"),
				JsonPath.read(challengeResponse, "$.claims.dih"));
	}

	/** 로그인 완료와 같은 상태(이 기기로 Access-Token 발급 + 현재 세션 등록) */
	private String bearer() {
		AccessToken token = tokens.createAccessToken(USER, UserRole.MID.getCode(), Sha256.hex(DEVICE_ID));
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return "Bearer " + token.getValue();
	}
}
