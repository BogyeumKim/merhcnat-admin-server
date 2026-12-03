package com.app.demo.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.OptionalLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * RFC 6238 부록 B 테스트 벡터(HMAC-SHA1, 시크릿 "12345678901234567890", 30초 step).
 * RFC 의 8자리 값 중 뒤 6자리가 6자리 TOTP 값이다.
 */
class Rfc6238TotpVerifierTest {

	/** ASCII "12345678901234567890" 의 Base32 */
	private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

	@ParameterizedTest(name = "T={0}s → {1}")
	@CsvSource({
			"59, 287082",
			"1111111109, 081804",
			"1111111111, 050471",
			"1234567890, 005924",
			"2000000000, 279037",
			"20000000000, 353130"})
	@DisplayName("RFC 6238 부록 B 벡터와 같은 코드를 받아들이고 그 time-step 을 돌려준다")
	void rfcVectors(long epochSeconds, String code) {
		Rfc6238TotpVerifier verifier = new Rfc6238TotpVerifier(Clock.fixed(Instant.ofEpochSecond(epochSeconds), ZoneOffset.UTC));

		OptionalLong step = verifier.verify(SECRET, code);

		assertThat(step).hasValue(epochSeconds / 30);
	}

	@ParameterizedTest
	@CsvSource({"287083", "28708", "２８７０８２"})
	@DisplayName("다른 코드·자릿수 오류·유니코드 숫자는 거부한다")
	void rejects(String code) {
		Rfc6238TotpVerifier verifier = new Rfc6238TotpVerifier(Clock.fixed(Instant.ofEpochSecond(59), ZoneOffset.UTC));

		assertThat(verifier.verify(SECRET, code)).isEmpty();
	}

	@ParameterizedTest
	@CsvSource(value = {"''", "'===='", "'  '"})
	@DisplayName("디코드하면 빈 시크릿('='·공백뿐)은 예외 없이 불일치다")
	void emptySecretIsMismatch(String secret) {
		Rfc6238TotpVerifier verifier = new Rfc6238TotpVerifier(Clock.fixed(Instant.ofEpochSecond(59), ZoneOffset.UTC));

		assertThat(verifier.verify(secret, "287082")).isEmpty();
	}
}
