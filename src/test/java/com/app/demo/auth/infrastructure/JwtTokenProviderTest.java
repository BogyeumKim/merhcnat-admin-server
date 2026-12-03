package com.app.demo.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.demo.auth.config.JwtProperties;
import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.ChallengeClaims;
import com.app.demo.global.security.AuthUser;
import com.app.demo.global.security.UserRole;
import com.app.demo.user.domain.DeviceInfo;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * JWT 발급·검증(Nimbus). 특히 jjwt 시절에 발급된 토큰이 그대로 검증되는지(배포 시 강제 로그아웃 없음)를 고정 토큰으로 확인한다.
 * 고정 토큰은 이전 jjwt 구현으로 아래 테스트 전용 키로 만든 것이다(2026-12-02T00:00Z 발급, access 24시간·mfa 15분·pwc 5분).
 */
class JwtTokenProviderTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final Instant ISSUED = Instant.parse("2026-12-02T00:00:00Z");
	private static final Clock AT_ISSUE = Clock.fixed(ISSUED.plusSeconds(60), ZONE);

	/** 키 길이별(HS256 35·36바이트 / HS384 48·49 / HS512 65·66) 테스트 전용 키 */
	private static final JwtProperties KEYS_HS256 = new JwtProperties(
			"test-access-secret-0123456789abcdef", "test-challenge-secret-0123456789abcd", 1440);
	private static final JwtProperties KEYS_HS384 = new JwtProperties(
			"test-access-secret-0123456789abcdef-0123456789ab", "test-challenge-secret-0123456789abcd-0123456789ab", 1440);
	private static final JwtProperties KEYS_HS512 = new JwtProperties(
			"test-access-secret-0123456789abcdef-0123456789abcdef-0123456789ab",
			"test-challenge-secret-0123456789abcd-0123456789abcdef-0123456789ab", 1440);

	private static final String LEGACY_ACCESS_HS256 = "eyJraWQiOiJhY2Nlc3MtdjEiLCJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJlNTlhY2YzMi0zZTlhLTRiNTYtYmUzNi05NjgzZDAwOTIxYzEiLCJhdWQiOlsiYWNjZXNzIl0sInR5cCI6ImFjY2VzcyIsImR2aCI6ImR2aGFzaCIsImlhdCI6MTc5NjE2OTYwMCwiZXhwIjoxNzk2MjU2MDAwLCJ1c2VyVHlwZSI6OX0.2UP5lVsxWxq1qKY4ghPRyYWv86obpvsHd9AL0Oenocc";
	private static final String LEGACY_MFA_HS256 = "eyJraWQiOiJjaGFsbGVuZ2UtdjEiLCJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJqdGktbWZhIiwiYXVkIjpbIm1mYSJdLCJ0eXAiOiJtZmEiLCJkaWQiOiJkZXYtMSIsInBsdCI6IklPUyIsImlhdCI6MTc5NjE2OTYwMCwiZXhwIjoxNzk2MTcwNTAwLCJvc3YiOiIxOC4wIiwibWRsIjoiaVBob25lIiwiYXBwIjoiMS4wLjAifQ.Fv_mo_OJ03rbrbtwexMLRfP68QQ_uhZC1KZWPpRagsU";
	private static final String LEGACY_PWC_HS256 = "eyJraWQiOiJjaGFsbGVuZ2UtdjEiLCJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJqdGktcHdjIiwiYXVkIjpbInB3YyJdLCJ0eXAiOiJwd2MiLCJkaWQiOiJkZXYtMSIsInBsdCI6IkFORFJPSUQiLCJpYXQiOjE3OTYxNjk2MDAsImV4cCI6MTc5NjE2OTkwMH0.xA_7_UpbwkKyHoMawI0C5tpcipkzjnCEvCyCUOiGqeY";
	private static final String LEGACY_ACCESS_HS384 = "eyJraWQiOiJhY2Nlc3MtdjEiLCJhbGciOiJIUzM4NCJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJmNGYwMDM5Yy04ZTZkLTQ0ZmMtODk0OC01YTBmYzFjZTc1ZjEiLCJhdWQiOlsiYWNjZXNzIl0sInR5cCI6ImFjY2VzcyIsImR2aCI6ImR2aGFzaCIsImlhdCI6MTc5NjE2OTYwMCwiZXhwIjoxNzk2MjU2MDAwLCJ1c2VyVHlwZSI6OX0.ybsKdBTkbQPWq9AkHo-LYsHjpzuPiVjooSstiLO9mgNP8Jyu2UbrqU6SzrGHYxF4";
	private static final String LEGACY_MFA_HS384 = "eyJraWQiOiJjaGFsbGVuZ2UtdjEiLCJhbGciOiJIUzM4NCJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJqdGktbWZhIiwiYXVkIjpbIm1mYSJdLCJ0eXAiOiJtZmEiLCJkaWQiOiJkZXYtMSIsInBsdCI6IklPUyIsImlhdCI6MTc5NjE2OTYwMCwiZXhwIjoxNzk2MTcwNTAwLCJvc3YiOiIxOC4wIiwibWRsIjoiaVBob25lIiwiYXBwIjoiMS4wLjAifQ.Z3bvaqoLl_I-zOOXBDdpMXz8lvpkEnwXTQW2Wf5j_5xCUixS8agDtx_c1pToMgyR";
	private static final String LEGACY_PWC_HS384 = "eyJraWQiOiJjaGFsbGVuZ2UtdjEiLCJhbGciOiJIUzM4NCJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJqdGktcHdjIiwiYXVkIjpbInB3YyJdLCJ0eXAiOiJwd2MiLCJkaWQiOiJkZXYtMSIsInBsdCI6IkFORFJPSUQiLCJpYXQiOjE3OTYxNjk2MDAsImV4cCI6MTc5NjE2OTkwMH0.o1cvNsmJdbATHRM8_tUrSfGcs0B0SXCyD3gQBuGm-ipZqpkTrnhnqLOGIK9pO1-g";
	private static final String LEGACY_ACCESS_HS512 = "eyJraWQiOiJhY2Nlc3MtdjEiLCJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJkODliZGU1Zi03ODQ3LTRjODItODU0YS1jMGUxNTkyMzhhMmYiLCJhdWQiOlsiYWNjZXNzIl0sInR5cCI6ImFjY2VzcyIsImR2aCI6ImR2aGFzaCIsImlhdCI6MTc5NjE2OTYwMCwiZXhwIjoxNzk2MjU2MDAwLCJ1c2VyVHlwZSI6OX0.G5iLl5kYcZw5gejmeEEBwdwtVi-6smcBPqxkjpqsu7LWm0wMJYFM_IjoYbwAYQujav48ZGVgeN037mriFtfARA";
	private static final String LEGACY_MFA_HS512 = "eyJraWQiOiJjaGFsbGVuZ2UtdjEiLCJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJqdGktbWZhIiwiYXVkIjpbIm1mYSJdLCJ0eXAiOiJtZmEiLCJkaWQiOiJkZXYtMSIsInBsdCI6IklPUyIsImlhdCI6MTc5NjE2OTYwMCwiZXhwIjoxNzk2MTcwNTAwLCJvc3YiOiIxOC4wIiwibWRsIjoiaVBob25lIiwiYXBwIjoiMS4wLjAifQ.jhE9ya7waKIzqLsuIKjW_XFti9ieRH01NHlOOjzZ9SNyrjRxOyMBwmpFFAg6fb6E7oc-tne9E8IvePQ9cKIyhg";
	private static final String LEGACY_PWC_HS512 = "eyJraWQiOiJjaGFsbGVuZ2UtdjEiLCJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJ1c2VyMDEiLCJqdGkiOiJqdGktcHdjIiwiYXVkIjpbInB3YyJdLCJ0eXAiOiJwd2MiLCJkaWQiOiJkZXYtMSIsInBsdCI6IkFORFJPSUQiLCJpYXQiOjE3OTYxNjk2MDAsImV4cCI6MTc5NjE2OTkwMH0.Y3ynCF8sJpYSHJngYh7uHL4xJ8TxIGkQKmHGd66_biRjhHYViqoLK2JV9vepn_BWESUQoHh1V9V9vtWEdru-gw";

	static Stream<Arguments> legacyTokens() {
		return Stream.of(
				Arguments.of(KEYS_HS256, LEGACY_ACCESS_HS256, LEGACY_MFA_HS256, LEGACY_PWC_HS256),
				Arguments.of(KEYS_HS384, LEGACY_ACCESS_HS384, LEGACY_MFA_HS384, LEGACY_PWC_HS384),
				Arguments.of(KEYS_HS512, LEGACY_ACCESS_HS512, LEGACY_MFA_HS512, LEGACY_PWC_HS512));
	}

	@ParameterizedTest
	@MethodSource("legacyTokens")
	@DisplayName("jjwt 시절 발급된 토큰(HS256·HS384·HS512)도 그대로 검증된다 — 배포 시 강제 로그아웃 없음")
	void legacyTokensStillVerify(JwtProperties keys, String access, String mfa, String pwc) {
		JwtTokenProvider provider = new JwtTokenProvider(keys, AT_ISSUE);

		AuthUser user = provider.parseAccessToken(access).orElseThrow();
		assertThat(user.getUserId()).isEqualTo("user01");
		assertThat(user.getDeviceIdHash()).isEqualTo("dvhash");
		assertThat(user.role()).contains(UserRole.VGRP);
		assertThat(user.getExpiresAt()).isEqualTo(ISSUED.plusSeconds(86_400));

		ChallengeClaims mfaClaims = provider.parseMfaToken(mfa).orElseThrow();
		assertThat(mfaClaims.getJti()).isEqualTo("jti-mfa");
		assertThat(mfaClaims.getDevice().getDeviceId()).isEqualTo("dev-1");
		assertThat(mfaClaims.getDevice().getOsVersion()).isEqualTo("18.0");

		ChallengeClaims pwcClaims = provider.parsePasswordChangeToken(pwc).orElseThrow();
		assertThat(pwcClaims.getJti()).isEqualTo("jti-pwc");
		assertThat(pwcClaims.getDevice().getPlatform()).isEqualTo("ANDROID");
	}

	@ParameterizedTest
	@MethodSource("legacyTokens")
	@DisplayName("토큰 종류(access·mfa·pwc)는 서로 대체할 수 없다")
	void tokenTypesAreNotInterchangeable(JwtProperties keys, String access, String mfa, String pwc) {
		JwtTokenProvider provider = new JwtTokenProvider(keys, AT_ISSUE);

		assertThat(provider.parseMfaToken(access)).isEmpty();
		assertThat(provider.parseAccessToken(mfa)).isEmpty();
		assertThat(provider.parsePasswordChangeToken(mfa)).isEmpty();
		assertThat(provider.parseMfaToken(pwc)).isEmpty();
	}

	@Test
	@DisplayName("새로 발급한 토큰은 키 길이에 맞는 알고리즘과 kid 로 서명되고 검증된다")
	void issuesWithKeyLengthAlgorithmAndKid() {
		JwtTokenProvider provider = new JwtTokenProvider(KEYS_HS512, AT_ISSUE);

		AccessToken token = provider.createAccessToken("user02", 1, "hash2", null);
		String mfa = provider.createMfaToken("user02", "jti-2", DeviceInfo.of("dev-2", "IOS", null, null, null), 900);

		assertThat(header(token.getValue())).contains("\"alg\":\"HS512\"").contains("\"kid\":\"access-v1\"");
		assertThat(header(mfa)).contains("\"alg\":\"HS512\"").contains("\"kid\":\"challenge-v1\"");
		AuthUser user = provider.parseAccessToken(token.getValue()).orElseThrow();
		assertThat(user.getJti()).isEqualTo(token.getJti());
		assertThat(user.role()).contains(UserRole.MID);
		assertThat(provider.parseMfaToken(mfa).orElseThrow().getDevice().getDeviceId()).isEqualTo("dev-2");
	}

	@Test
	@DisplayName("만료된 토큰은 거부한다(서버 Clock 기준)")
	void rejectsExpired() {
		JwtTokenProvider expired = new JwtTokenProvider(KEYS_HS256, Clock.fixed(ISSUED.plusSeconds(901), ZONE));

		assertThat(expired.parseMfaToken(LEGACY_MFA_HS256)).isEmpty();
		assertThat(expired.parseAccessToken(LEGACY_ACCESS_HS256)).isPresent(); // access 는 24시간
	}

	@Test
	@DisplayName("다른 키로 서명한 토큰은 거부한다")
	void rejectsOtherKey() {
		JwtTokenProvider other = new JwtTokenProvider(KEYS_HS384, AT_ISSUE);

		assertThat(other.parseAccessToken(LEGACY_ACCESS_HS256)).isEmpty();
	}

	@Test
	@DisplayName("alg none·다른 알고리즘·kid 없음·허용 묶음 밖 kid·형식 불량은 거부한다")
	void rejectsTamperedHeaders() {
		JwtTokenProvider provider = new JwtTokenProvider(KEYS_HS256, AT_ISSUE);
		String[] parts = LEGACY_ACCESS_HS256.split("\\.", -1);

		String none = encode("{\"kid\":\"access-v1\",\"alg\":\"none\"}") + "." + parts[1] + ".";
		String hs512Header = encode("{\"kid\":\"access-v1\",\"alg\":\"HS512\"}") + "." + parts[1] + "." + parts[2];
		String noKid = encode("{\"alg\":\"HS256\"}") + "." + parts[1] + "." + parts[2];
		String unknownKid = encode("{\"kid\":\"challenge-v1\",\"alg\":\"HS256\"}") + "." + parts[1] + "." + parts[2];

		assertThat(provider.parseAccessToken(none)).isEmpty();
		assertThat(provider.parseAccessToken(hs512Header)).isEmpty();
		assertThat(provider.parseAccessToken(noKid)).isEmpty();
		assertThat(provider.parseAccessToken(unknownKid)).isEmpty();
		assertThat(provider.parseAccessToken("not-a-jwt")).isEmpty();
	}

	private static String header(String jwt) {
		return new String(Base64.getUrlDecoder().decode(jwt.split("\\.", -1)[0]), StandardCharsets.UTF_8);
	}

	private static String encode(String json) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}
}
