package com.korpay.merchant.auth.infrastructure.biometric;

import com.korpay.merchant.auth.domain.model.BiometricKey;
import com.korpay.merchant.auth.domain.model.BiometricSigningClaims;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * 생체 서명(JWS compact, ES256) 검증 — Nimbus JOSE + JWT.
 * 순서: 형식 → 헤더(alg = ES256 만, typ 은 없거나 JWT, kid 는 있으면 이 키의 ID) → 서명(이 공개키, R||S 64바이트) → 클레임.
 * 클레임은 서버가 저장한 챌린지로 만든 기대값과 모두 같아야 하고, 시각은 폰 시계 오차(clock-skew-seconds)만큼만 허용한다.
 * 실제 만료·재사용 방지는 Redis 챌린지(TTL·GETDEL)가 맡는다.
 */
@Component
@RequiredArgsConstructor
public class BiometricSignatureVerifier {

	private final BiometricProperties props;
	private final Clock clock;

	/**
	 * 확인: 이 키의 서명(alg ES256 만) → 클레임(nonce·aud·azp·purpose·dih) = 기대값 → iat 허용 오차(exp 는 있으면).
	 * 헤더 kid 는 키를 고르는 데 쓰지 않고, 있으면 이 키 ID 와 같아야 한다.
	 */
	public boolean verifies(BiometricKey key, String jws, BiometricSigningClaims expected) {
		try {
			SignedJWT jwt = SignedJWT.parse(jws);
			return headerAllowed(jwt.getHeader(), key)
					&& jwt.verify(new ECDSAVerifier(key.publicKey()))
					&& claimsMatch(jwt.getJWTClaimsSet(), expected);
		} catch (ParseException | JOSEException _) {
			return false; // 형식 불량·키 불일치는 실패와 같다
		}
	}

	/** alg 는 ES256 만(none·HS256 등 거부), typ 은 없거나 JWT, kid 는 고르는 데 쓰지 않고 있으면 이 키의 ID 와 같아야 한다 */
	private static boolean headerAllowed(JWSHeader header, BiometricKey key) {
		JOSEObjectType typ = header.getType();
		String kid = header.getKeyID();
		return JWSAlgorithm.ES256.equals(header.getAlgorithm())
				&& (typ == null || JOSEObjectType.JWT.equals(typ))
				&& (kid == null || kid.equals(key.keyId()));
	}

	/** 서버 챌린지로 만든 기대값과 모두 같고, iat 는 서버 시각 ± 허용 오차 안, exp 는 있으면 서버 시각 - 허용 오차 이후 */
	private boolean claimsMatch(JWTClaimsSet claims, BiometricSigningClaims expected) throws ParseException {
		Instant now = clock.instant();
		Duration skew = Duration.ofSeconds(props.getClockSkewSeconds());
		return expected.getNonce().equals(claims.getStringClaim("nonce"))
				&& List.of(expected.getAud()).equals(claims.getAudience())
				&& expected.getAzp().equals(claims.getStringClaim("azp"))
				&& expected.getPurpose().equals(claims.getStringClaim("purpose"))
				&& expected.getDih().equals(claims.getStringClaim("dih"))
				&& issuedNearNow(claims.getIssueTime(), now, skew)
				&& notExpired(claims.getExpirationTime(), now, skew);
	}

	private static boolean issuedNearNow(@Nullable Date iat, Instant now, Duration skew) {
		return iat != null && !iat.toInstant().isBefore(now.minus(skew)) && !iat.toInstant().isAfter(now.plus(skew));
	}

	private static boolean notExpired(@Nullable Date exp, Instant now, Duration skew) {
		return exp == null || !exp.toInstant().isBefore(now.minus(skew));
	}
}
