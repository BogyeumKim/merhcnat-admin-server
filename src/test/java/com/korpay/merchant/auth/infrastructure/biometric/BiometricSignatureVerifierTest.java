package com.korpay.merchant.auth.infrastructure.biometric;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.auth.domain.model.BiometricKey;
import com.korpay.merchant.auth.domain.model.BiometricSigningClaims;
import com.korpay.merchant.auth.domain.model.BiometricTestKeys;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.PlainHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 생체 서명(JWS ES256) 검증: 헤더(alg·typ·kid) → 서명(등록 공개키) → 클레임(챌린지 기대값·시각) */
class BiometricSignatureVerifierTest {

	private static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");
	private static final BiometricSigningClaims EXPECTED =
			BiometricSigningClaims.with()
					.nonce("nonce-1")
					.aud("merchant-api")
					.azp("korpay-merchant-app")
					.purpose("LOGIN")
					.dih("device-hash")
					.create();

	private final BiometricSignatureVerifier verifier =
			new BiometricSignatureVerifier(BiometricTestKeys.PROPS, Clock.fixed(NOW, ZoneId.of("Asia/Seoul")));
	private final KeyPair pair = BiometricTestKeys.p256();
	private final BiometricKey key = BiometricKey.parse(BiometricTestKeys.publicKey(pair));

	@Test
	@DisplayName("앱이 서버 클레임 + iat 를 등록 키로 ES256 서명하면 통과(typ JWT·kid 가 이 키 ID 여도 통과)")
	void validJws() {
		JWSHeader withKid = new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).keyID(key.keyId()).build();

		assertThat(verifier.verifies(key, BiometricTestKeys.jws(pair, EXPECTED, NOW), EXPECTED)).isTrue();
		assertThat(verifier.verifies(key, BiometricTestKeys.sign(pair, withKid, claims().build()), EXPECTED)).isTrue();
		assertThat(verifier.verifies(key, BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256), claims().build()), EXPECTED)).isTrue();
	}

	@Test
	@DisplayName("다른 키로 서명·kid 가 다른 키·typ 이 JWT 가 아니면 실패")
	void wrongKeyOrHeader() {
		JWSHeader otherKid = new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("other-key").build();
		JWSHeader otherTyp = new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType("dpop+jwt")).build();

		assertThat(verifier.verifies(key, BiometricTestKeys.jws(BiometricTestKeys.p256(), EXPECTED, NOW), EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, BiometricTestKeys.sign(pair, otherKid, claims().build()), EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, BiometricTestKeys.sign(pair, otherTyp, claims().build()), EXPECTED)).isFalse();
	}

	@Test
	@DisplayName("alg 변조(HS256·none)·DER 서명(이전 형식)·형식 불량은 실패")
	void tamperedAlgorithmOrFormat() throws JOSEException {
		SignedJWT hs256 = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims().build());
		hs256.sign(new MACSigner("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)));
		String none = new PlainJWT(new PlainHeader(), claims().build()).serialize();

		assertThat(verifier.verifies(key, hs256.serialize(), EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, none, EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, derSigned(), EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, "not-a-jws", EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, "a.b.c", EXPECTED)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"nonce", "azp", "purpose", "dih"})
	@DisplayName("서명이 맞아도 클레임 하나라도 챌린지와 다르면 실패")
	void claimMismatch(String claim) {
		String jws = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256), claims().claim(claim, "tampered").build());

		assertThat(verifier.verifies(key, jws, EXPECTED)).isFalse();
	}

	@Test
	@DisplayName("aud 가 다르거나 여러 개면 실패, 클레임 누락(nonce·iat)도 실패")
	void audienceAndMissingClaims() {
		String otherAud = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256), claims().audience("other-api").build());
		String multiAud = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256),
				claims().audience(List.of("merchant-api", "other-api")).build());
		String noNonce = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256), claims().claim("nonce", null).build());
		String noIat = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256), claims().issueTime(null).build());

		assertThat(verifier.verifies(key, otherAud, EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, multiAud, EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, noNonce, EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, noIat, EXPECTED)).isFalse();
	}

	@Test
	@DisplayName("iat 는 서버 시각 ±300초 안만, exp 는 있으면 서버 시각 -300초 이후만 통과")
	void timeWindow() {
		assertThat(verifier.verifies(key, BiometricTestKeys.jws(pair, EXPECTED, NOW.minusSeconds(300)), EXPECTED)).isTrue();
		assertThat(verifier.verifies(key, BiometricTestKeys.jws(pair, EXPECTED, NOW.plusSeconds(300)), EXPECTED)).isTrue();
		assertThat(verifier.verifies(key, BiometricTestKeys.jws(pair, EXPECTED, NOW.minusSeconds(301)), EXPECTED)).isFalse();
		assertThat(verifier.verifies(key, BiometricTestKeys.jws(pair, EXPECTED, NOW.plusSeconds(301)), EXPECTED)).isFalse();

		String validExp = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256),
				claims().expirationTime(Date.from(NOW.plusSeconds(120))).build());
		String expired = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256),
				claims().expirationTime(Date.from(NOW.minusSeconds(301))).build());
		assertThat(verifier.verifies(key, validExp, EXPECTED)).isTrue();
		assertThat(verifier.verifies(key, expired, EXPECTED)).isFalse();
	}

	private static JWTClaimsSet.Builder claims() {
		return BiometricTestKeys.claimsSet(EXPECTED, NOW);
	}

	/** 같은 헤더·클레임을 JWS 표준(R||S) 대신 DER 서명으로 붙인 값 */
	private String derSigned() {
		try {
			String jws = BiometricTestKeys.jws(pair, EXPECTED, NOW);
			String signingInput = jws.substring(0, jws.lastIndexOf('.'));
			Signature signer = Signature.getInstance("SHA256withECDSA");
			signer.initSign(pair.getPrivate());
			signer.update(signingInput.getBytes(StandardCharsets.US_ASCII));
			return signingInput + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
