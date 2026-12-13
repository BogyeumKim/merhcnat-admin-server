package com.korpay.merchant.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.auth.infrastructure.jwt.AccessTokenFixture;
import com.korpay.merchant.auth.infrastructure.jwt.JwtProperties;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.support.security.UserRole;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserEntity;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserMapper;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * 생체 등록 본인 확인(step-up) API 전체 흐름(로컬 DB·Redis, 고정 OTP 000000): 로그인 300초 뒤 등록 챌린지 400 STEP_UP_REQUIRED
 * → 시작 → 발송 → 확인 → 등록 챌린지 200(1회) → 다시 400. 임시 사용자는 끝나면 삭제한다
 */
@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class StepUpApiTest {

	private static final String USER = "zz_stepup_api_test";
	private static final String DEVICE_ID = "zz-stepup-api-device";
	private static final String PHONE = "01000000000";

	@Autowired
	MockMvc mvc;

	@Autowired
	JwtProperties jwtProps;

	@Autowired
	SessionStore sessions;

	@Autowired
	UserMapper userMapper;

	@Autowired
	UserInfoRepository infos;

	@Autowired
	Clock clock;

	@BeforeEach
	void setUp() {
		userMapper.deleteById(USER);
		UserEntity user = UserEntity.with()
				.userId(USER)
				.password(PasswordHash.of("ZzStep1234!"))
				.loginType(1)
				.userType(UserRole.MID.getCode())
				.useType(0)
				.passwordFailCount(0)
				.phoneNumberEnc(PHONE)
				.lastChangePw(LocalDateTime.now(clock))
				.create();
		userMapper.insert(user);
		infos.findOrCreate(USER);
		infos.registerDevice(USER, DeviceInfo.of(DEVICE_ID, "ANDROID", null, null, null), Sha256.hex("zz-stepup-secret"));
	}

	@AfterEach
	void tearDown() {
		sessions.delete(USER);
		userMapper.deleteById(USER);
	}

	@Test
	@DisplayName("로그인 300초 뒤: 등록 챌린지 400 STEP_UP_REQUIRED → 시작·발송·확인 200 → 등록 챌린지 200 한 번 → 다시 400, 로그인 직후는 바로 200")
	void stepUpThenEnrollChallengeOnce(CapturedOutput output) throws Exception {
		String old = bearer(clock.instant().minusSeconds(301));
		challenge(old).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));

		mvc.perform(post("/api/users/me/step-up").header("Authorization", old))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.channels[0].channel").value("KAKAO"))
				.andExpect(jsonPath("$.channels[1].channel").value("SMS"))
				.andExpect(jsonPath("$.channels[1].destination").isString())
				.andExpect(jsonPath("$.expiresInSeconds").value(300));
		send(old, "SMS")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.channel").value("SMS"))
				.andExpect(jsonPath("$.expiresInSeconds").value(180))
				.andExpect(jsonPath("$.resendAfterSeconds").isNumber());
		verify(old, "000000")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.verified").value(true))
				.andExpect(jsonPath("$.expiresInSeconds").value(300));

		challenge(old).andExpect(status().isOk()).andExpect(jsonPath("$.challengeId").isString());
		challenge(old).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));

		challenge(bearer(clock.instant())).andExpect(status().isOk()); // 로그인 직후(recent-auth)

		assertThat(output).contains("event=BIO_ENROLL_CHALLENGE result=STEP_UP_REQUIRED status=400",
				"event=STEP_UP_START result=SUCCESS status=200", "event=STEP_UP_OTP_SEND result=SUCCESS status=200",
				"event=STEP_UP_OTP_VERIFY result=SUCCESS status=200");
		assertThat(output).doesNotContain(PHONE);
		assertThat(auditLines(output, "event=BIO_ENROLL_CHALLENGE result=SUCCESS"))
				.anyMatch(line -> line.contains("reason=STEP_UP"))       // 본인 확인 성공 표시로 통과
				.anyMatch(line -> line.contains("reason=RECENT_AUTH"));  // 2단계 인증 직후라 통과
	}

	@Test
	@DisplayName("비밀번호 변경으로 재발급된 토큰은 2단계 인증 시각(auth_time)을 이어받아 300초 창이 다시 열리지 않는다, auth_time 없는 옛 토큰도 본인 확인 필요")
	void passwordChangeDoesNotReopenRecentAuth() throws Exception {
		String old = bearer(clock.instant().minusSeconds(301));
		String body = mvc.perform(post("/api/users/me/password").header("Authorization", old).contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"ZzStep1234!\",\"newPassword\":\"ZzStep5678!\"}"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String reissued = "Bearer " + JsonPath.<String>read(body, "$.accessToken");

		challenge(reissued).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));

		AccessToken legacy = AccessTokenFixture.withoutAuthTime(jwtProps, clock.instant(), USER, UserRole.MID.getCode(), Sha256.hex(DEVICE_ID));
		sessions.save(USER, Session.with().jti(legacy.getJti()).issuedAt(clock.instant()).create(), Duration.ofMinutes(5));
		challenge("Bearer " + legacy.getValue()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
	}

	@Test
	@DisplayName("정지된 계정은 남은 토큰으로 본인 확인·등록 챌린지를 할 수 없다(400 ACCOUNT_SUSPENDED)")
	void suspendedAccountRejected() throws Exception {
		String fresh = bearer(clock.instant());
		userMapper.update(null, Wrappers.lambdaUpdate(UserEntity.class).eq(UserEntity::getUserId, USER).set(UserEntity::getUseType, 1)); // 정지

		mvc.perform(post("/api/users/me/step-up").header("Authorization", fresh))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		challenge(fresh).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
	}

	@Test
	@DisplayName("틀린 인증번호는 400 STEP_UP_OTP_INVALID(로그인 실패 횟수 +1), 맞으면 0 으로 되돌리고 같은 번호는 다시 쓸 수 없다")
	void wrongOtpCountsAndSuccessResets() throws Exception {
		String old = bearer(clock.instant().minusSeconds(301));
		mvc.perform(post("/api/users/me/step-up").header("Authorization", old)).andExpect(status().isOk());
		send(old, "SMS").andExpect(status().isOk());

		verify(old, "111111")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("STEP_UP_OTP_INVALID"))
				.andExpect(jsonPath("$.data.remainingAttempts").value(4));
		assertThat(userMapper.selectById(USER).getPasswordFailCount()).isEqualTo(1);

		verify(old, "000000").andExpect(status().isOk());
		assertThat(userMapper.selectById(USER).getPasswordFailCount()).isZero();
		verify(old, "000000").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_EXPIRED"));
	}

	@Test
	@DisplayName("한도 직전에 틀리면 400 ACCOUNT_LOCKED + 세션 삭제(로그인 잠금과 같은 카운터)")
	void locksWithLoginCounter() throws Exception {
		String old = bearer(clock.instant().minusSeconds(301));
		mvc.perform(post("/api/users/me/step-up").header("Authorization", old)).andExpect(status().isOk());
		send(old, "SMS").andExpect(status().isOk());
		userMapper.update(null, Wrappers.lambdaUpdate(UserEntity.class).eq(UserEntity::getUserId, USER).set(UserEntity::getPasswordFailCount, 4));

		verify(old, "111111").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
		mvc.perform(post("/api/users/me/step-up").header("Authorization", old))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
	}

	@Test
	@DisplayName("본인 확인 성공 뒤 세션이 바뀌면(새 로그인) 성공 표시는 쓸 수 없다. 시작 전 발송은 400 STEP_UP_EXPIRED")
	void boundToSession() throws Exception {
		String old = bearer(clock.instant().minusSeconds(301));
		send(old, "SMS").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_EXPIRED"));
		mvc.perform(post("/api/users/me/step-up").header("Authorization", old)).andExpect(status().isOk());
		send(old, "SMS").andExpect(status().isOk());
		verify(old, "000000").andExpect(status().isOk());

		String replaced = bearer(clock.instant().minusSeconds(301)); // 같은 사용자 새 세션(다른 jti)

		challenge(old).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REPLACED"));
		challenge(replaced).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
	}

	/** 이 조건을 포함한 감사 로그 줄들 */
	private static List<String> auditLines(CapturedOutput output, String contains) {
		return output.getOut().lines().filter(line -> line.contains(contains)).toList();
	}

	private ResultActions challenge(String bearer) throws Exception {
		return mvc.perform(post("/api/users/me/biometric/challenge").header("Authorization", bearer));
	}

	private ResultActions send(String bearer, String channel) throws Exception {
		return mvc.perform(post("/api/users/me/step-up/otp/send").header("Authorization", bearer)
				.contentType(MediaType.APPLICATION_JSON).content("{\"channel\":\"%s\"}".formatted(channel)));
	}

	private ResultActions verify(String bearer, String otp) throws Exception {
		return mvc.perform(post("/api/users/me/step-up/otp/verify").header("Authorization", bearer)
				.contentType(MediaType.APPLICATION_JSON).content("{\"otp\":\"%s\"}".formatted(otp)));
	}

	/** 지정 시각에 로그인 완료한 것과 같은 상태(이 기기로 Access-Token 발급 + 현재 세션 등록) */
	private String bearer(Instant issuedAt) {
		AccessToken token = AccessTokenFixture.issuedAt(jwtProps, issuedAt, USER, UserRole.MID.getCode(), Sha256.hex(DEVICE_ID));
		sessions.save(USER, Session.with().jti(token.getJti()).issuedAt(issuedAt).create(), Duration.ofMinutes(5));
		return "Bearer " + token.getValue();
	}
}
