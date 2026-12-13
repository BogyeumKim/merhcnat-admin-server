package com.korpay.merchant.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.BiometricSigningClaims;
import com.korpay.merchant.auth.domain.model.BiometricTestKeys;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.support.security.UserRole;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserEntity;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserMapper;
import com.jayway.jsonpath.JsonPath;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

/**
 * 생체 2단계 인증 API 전체 흐름(로컬 DB·Redis): 등록 → 로그인(id/pw) MFA_REQUIRED + biometric → biometric/verify → 해제.
 * 임시 사용자는 끝나면 삭제한다
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class BiometricApiTest {

	private static final String USER = "zz_bio_api_test";
	private static final String PASSWORD = "ZzBio1234!";
	private static final String DEVICE_ID = "zz-bio-api-device";
	private static final String DEVICE_SECRET = "zz-bio-api-secret";
	private static final Pattern ATT = Pattern.compile("event=(LOGIN|BIO_VERIFY) result=\\S+ status=\\d+ user=\\S+ att=(\\S+)");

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
		UserEntity user = UserEntity.with()
				.userId(USER)
				.password(PasswordHash.of(PASSWORD))
				.loginType(1)
				.userType(UserRole.MID.getCode())
				.useType(0)
				.passwordFailCount(0)
				.lastChangePw(LocalDateTime.now(clock))
				.create();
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
	@DisplayName("등록 → 로그인 MFA_REQUIRED + biometric → biometric/verify 200 SUCCESS(실패 횟수 0, 기기 비밀키 회전, login 과 같은 att) → 같은 challengeToken 의 OTP 는 401 CHALLENGE_EXPIRED")
	void enrollThenBiometricSecondFactor(CapturedOutput output) throws Exception {
		String keyId = enroll();

		String login = login(DEVICE_SECRET);
		assertThat(keyId).hasSize(64).matches("[0-9a-f]{64}");
		assertThat((String) JsonPath.read(login, "$.biometric.keyId")).isEqualTo(keyId.substring(0, 8));
		String verified = mvc.perform(post("/api/auth/biometric/verify").contentType(MediaType.APPLICATION_JSON).content(signedVerify(login)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.step").value("SUCCESS"))
				.andExpect(jsonPath("$.accessToken").isString())
				.andExpect(jsonPath("$.biometricEnrolled").value(true))
				.andExpect(jsonPath("$.biometricKeyId").value(keyId.substring(0, 8)))
				.andReturn().getResponse().getContentAsString();
		assertThat(userMapper.selectById(USER).getPasswordFailCount()).isZero();

		// OTP 와 같이 기기 비밀키를 새로 발급(회전): 응답 값의 해시만 저장
		String rotated = JsonPath.read(verified, "$.deviceSecret");
		assertThat(rotated).isNotEqualTo(DEVICE_SECRET);
		assertThat(infos.findOrCreate(USER).getDeviceSecretHash()).isEqualTo(Sha256.hex(rotated));

		String otpVerify = "{\"challengeToken\":\"%s\",\"channel\":\"SMS\",\"otp\":\"000000\"}".formatted(challengeToken(login));
		mvc.perform(post("/api/auth/otp/verify").contentType(MediaType.APPLICATION_JSON).content(otpVerify))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED"));

		assertThat(output).contains("event=BIO_ENROLL result=SUCCESS status=200", "event=BIO_VERIFY result=SUCCESS status=200");
		assertThat(sameAttempt(output.toString())).isTrue();
		assertThat(output).doesNotContain(DEVICE_SECRET, rotated, BiometricTestKeys.publicKey(pair));

		// 회전 뒤: 이전 값으로는 생체를 제공하지 않고 새 값으로는 제공(같은 기기라 생체 키 유지)
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(DEVICE_SECRET)))
				.andExpect(jsonPath("$.biometric").doesNotExist());
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(rotated)))
				.andExpect(jsonPath("$.biometric.challengeId").isString());
	}

	@Test
	@DisplayName("로그인 완료 응답의 analyticsId 는 UUID v4 이고, 같은 사용자의 다음 로그인 완료에도 같은 값이다(DB 에 한 번 저장)")
	void analyticsIdIsStableAcrossLogins() throws Exception {
		enroll();
		String first = mvc.perform(post("/api/auth/biometric/verify").contentType(MediaType.APPLICATION_JSON)
						.content(signedVerify(login(DEVICE_SECRET))))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String analyticsId = JsonPath.read(first, "$.analyticsId");
		assertThat(analyticsId).matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");

		String rotated = JsonPath.read(first, "$.deviceSecret");
		mvc.perform(post("/api/auth/biometric/verify").contentType(MediaType.APPLICATION_JSON)
						.content(signedVerify(login(rotated), rotated)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.analyticsId").value(analyticsId));
		assertThat(infos.ensureAnalyticsId(USER, "00000000-0000-4000-8000-00000000bb01")).isEqualTo(analyticsId); // 저장된 값 그대로
	}

	@Test
	@DisplayName("MFA 챌린지가 이미 소진된 시도(OTP 로 끝난 경우와 같음)의 biometric/verify 는 401 CHALLENGE_EXPIRED")
	void consumedAttemptRejected() throws Exception {
		enroll();
		String login = login(DEVICE_SECRET);
		String jti = tokens.parseMfaToken(challengeToken(login)).orElseThrow().getJti();
		assertThat(infos.consumeMfa(USER, jti)).isTrue();

		mvc.perform(post("/api/auth/biometric/verify").contentType(MediaType.APPLICATION_JSON).content(signedVerify(login)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED"));
	}

	@Test
	@DisplayName("등록 기기도 OTP 를 생략하지 않는다: 생체 키가 없거나 기기 비밀키가 틀리면 MFA_REQUIRED 에 biometric 이 없다. 해제 후도 같다")
	void biometricOfferedOnlyWhenEnrolledAndTrusted() throws Exception {
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(DEVICE_SECRET)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.step").value("MFA_REQUIRED"))
				.andExpect(jsonPath("$.biometric").doesNotExist());

		enroll();
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody("wrong-secret")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.biometric").doesNotExist());

		mvc.perform(delete("/api/users/me/biometric").header("Authorization", bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enrolled").value(false));
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(DEVICE_SECRET)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.biometric").doesNotExist());
	}

	@Test
	@DisplayName("biometric 은 {challengeId, expiresInSeconds, claims{nonce=challengeId, aud, azp, purpose=LOGIN, dih}}")
	void biometricShape() throws Exception {
		enroll();
		String login = login(DEVICE_SECRET);

		assertThat((Integer) JsonPath.read(login, "$.biometric.expiresInSeconds")).isEqualTo(120);
		assertThat((String) JsonPath.read(login, "$.biometric.claims.aud")).isEqualTo("merchant-api");
		assertThat((String) JsonPath.read(login, "$.biometric.claims.azp")).isEqualTo("korpay-merchant-app");
		assertThat((String) JsonPath.read(login, "$.biometric.claims.purpose")).isEqualTo("LOGIN");
		assertThat((String) JsonPath.read(login, "$.biometric.claims.dih")).isEqualTo(Sha256.hex(DEVICE_ID));
		assertThat((String) JsonPath.read(login, "$.biometric.claims.nonce")).isEqualTo(JsonPath.read(login, "$.biometric.challengeId"));
	}

	@Test
	@DisplayName("다른 키의 서명은 401 BIOMETRIC_INVALID, 실패 횟수 +1, 생체 등록 유지")
	void wrongSignatureCountsAndKeepsEnrollment() throws Exception {
		enroll();
		String login = login(DEVICE_SECRET);
		String body = "{\"challengeToken\":\"%s\",\"challengeId\":\"%s\",\"jws\":\"%s\",\"deviceSecret\":\"%s\"}".formatted(
				challengeToken(login), JsonPath.read(login, "$.biometric.challengeId"),
				BiometricTestKeys.jws(BiometricTestKeys.p256(), claims(login), clock.instant()), DEVICE_SECRET);

		mvc.perform(post("/api/auth/biometric/verify").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("BIOMETRIC_INVALID"));
		assertThat(userMapper.selectById(USER).getPasswordFailCount()).isEqualTo(1);
		assertThat(infos.find(USER).orElseThrow().hasBiometricKey()).isTrue();
	}

	@Test
	@DisplayName("등록 API 는 Bearer 가 필요하다(401)")
	void enrollRequiresAuth() throws Exception {
		mvc.perform(post("/api/users/me/biometric/challenge")).andExpect(status().isUnauthorized());
	}

	/** 등록 챌린지 → 이 테스트 키로 등록. 등록 응답의 keyId(SPKI DER SHA-256 hex 64자)를 돌려준다 */
	private String enroll() throws Exception {
		String bearer = bearer();
		String enrollChallenge = mvc.perform(post("/api/users/me/biometric/challenge").header("Authorization", bearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.keyId").doesNotExist()) // 등록 챌린지에는 keyId 가 없다(null 생략)
				.andReturn().getResponse().getContentAsString();
		String enrollBody = """
				{"challengeId":"%s","publicKey":"%s","jws":"%s","deviceSecret":"%s","platform":"android"}"""
				.formatted(JsonPath.read(enrollChallenge, "$.challengeId"), BiometricTestKeys.publicKey(pair),
						BiometricTestKeys.jws(pair, rootClaims(enrollChallenge), clock.instant()), DEVICE_SECRET);
		String enrolled = mvc.perform(post("/api/users/me/biometric").header("Authorization", bearer)
						.contentType(MediaType.APPLICATION_JSON).content(enrollBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enrolled").value(true))
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(enrolled, "$.keyId");
	}

	/** id/pw 로그인(200 MFA_REQUIRED) 응답 본문 */
	private String login(String deviceSecret) throws Exception {
		return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(deviceSecret)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.step").value("MFA_REQUIRED"))
				.andReturn().getResponse().getContentAsString();
	}

	private static String loginBody(String deviceSecret) {
		return "{\"userId\":\"%s\",\"password\":\"%s\",\"device\":{\"deviceId\":\"%s\",\"platform\":\"ANDROID\",\"deviceSecret\":\"%s\"}}"
				.formatted(USER, PASSWORD, DEVICE_ID, deviceSecret);
	}

	/** 로그인 응답의 biometric 을 이 테스트 키로 서명한 verify 요청 본문 */
	private String signedVerify(String login) {
		return signedVerify(login, DEVICE_SECRET);
	}

	private String signedVerify(String login, String deviceSecret) {
		return "{\"challengeToken\":\"%s\",\"challengeId\":\"%s\",\"jws\":\"%s\",\"deviceSecret\":\"%s\"}".formatted(
				challengeToken(login), JsonPath.read(login, "$.biometric.challengeId"),
				BiometricTestKeys.jws(pair, claims(login), clock.instant()), deviceSecret);
	}

	private static String challengeToken(String login) {
		return JsonPath.read(login, "$.challengeToken");
	}

	/** 로그인 응답의 biometric.claims → 서명할 클레임 */
	private static BiometricSigningClaims claims(String login) {
		return BiometricSigningClaims.with()
				.nonce(JsonPath.read(login, "$.biometric.claims.nonce"))
				.aud(JsonPath.read(login, "$.biometric.claims.aud"))
				.azp(JsonPath.read(login, "$.biometric.claims.azp"))
				.purpose(JsonPath.read(login, "$.biometric.claims.purpose"))
				.dih(JsonPath.read(login, "$.biometric.claims.dih"))
				.create();
	}

	/** 등록 챌린지 응답(최상위 claims) → 서명할 클레임 */
	private static BiometricSigningClaims rootClaims(String challengeResponse) {
		return BiometricSigningClaims.with()
				.nonce(JsonPath.read(challengeResponse, "$.claims.nonce"))
				.aud(JsonPath.read(challengeResponse, "$.claims.aud"))
				.azp(JsonPath.read(challengeResponse, "$.claims.azp"))
				.purpose(JsonPath.read(challengeResponse, "$.claims.purpose"))
				.dih(JsonPath.read(challengeResponse, "$.claims.dih"))
				.create();
	}

	/** 마지막 LOGIN 감사 줄과 BIO_VERIFY 감사 줄의 att 가 같은지(같은 로그인 시도) */
	private static boolean sameAttempt(String output) {
		Matcher m = ATT.matcher(output);
		String loginAtt = null;
		String verifyAtt = null;
		while (m.find()) {
			if (m.group(1).equals("LOGIN")) {
				loginAtt = m.group(2);
			} else {
				verifyAtt = m.group(2);
			}
		}
		return loginAtt != null && !loginAtt.equals("-") && loginAtt.equals(verifyAtt);
	}

	/** 로그인 완료와 같은 상태(이 기기로 Access-Token 발급 + 현재 세션 등록) */
	private String bearer() {
		AccessToken token = tokens.createAccessToken(USER, UserRole.MID.getCode(), Sha256.hex(DEVICE_ID), Instant.now());
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(Instant.now()).create(), Duration.ofMinutes(5));
		return "Bearer " + token.getValue();
	}
}
