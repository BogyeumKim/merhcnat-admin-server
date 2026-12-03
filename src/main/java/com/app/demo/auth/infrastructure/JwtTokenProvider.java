package com.app.demo.auth.infrastructure;

import com.app.demo.auth.config.JwtProperties;
import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.ChallengeClaims;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.global.security.AuthUser;
import com.app.demo.global.security.UserRole;
import com.app.demo.user.domain.DeviceInfo;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * JWT(HMAC-SHA) 기반 {@link TokenProvider} 구현. Spring Security 의 Nimbus 발급기·검증기를 쓴다. 세 종류를 발급하며 서로 대체할 수 없다.
 * <ul>
 *   <li>access: 로그인 완료 후 Authorization: Bearer 로 쓰는 토큰 (access 키, aud=access)</li>
 *   <li>mfa   : id/pw 통과 후 OTP 단계에서만 쓰는 챌린지 토큰 (challenge 키, aud=mfa)</li>
 *   <li>pwc   : 비밀번호 변경 단계에서만 쓰는 챌린지 토큰 (challenge 키, aud=pwc)</li>
 * </ul>
 * 검증 시 서명 키·알고리즘·aud·typ·만료가 모두 기대값이어야 한다. 서명 키는 kid 헤더로 고르되(키 교체 대비), 토큰 종류마다 허용한 키 묶음
 * 안에서만 찾는다: access 는 access 키만, 챌린지는 챌린지 키만. 그래야 한쪽 키가 유출돼도 다른 종류의 토큰을 위조할 수 없다.
 * 키를 교체할 때는 새 kid(예: access-v2)로 서명하고, 기존 토큰이 만료될 때까지 이전 kid 도 묶음에 남겨 둔다.
 * <p>
 * 알고리즘은 키 길이로 정한다(64바이트 이상 HS512, 48바이트 이상 HS384, 그 외 HS256 — 이전 jjwt 구현과 같은 규칙이라 이미 발급된 토큰도
 * 그대로 검증된다). 검증은 그 키의 알고리즘 하나만 받는다(none·다른 알고리즘 거부).
 * Access-Token 에는 기기 ID 원문 대신 SHA-256 해시(dvh)만 싣는다. 챌린지 토큰은 기기 등록에 필요한 기기 정보를
 * 원문으로 싣지만 수명이 짧고(최대 15분) 로그인 완료 전에만 쓰인다.
 */
@Component
class JwtTokenProvider implements TokenProvider {

	private static final String TYP = "typ";
	/** 2단계 인증 완료 시각(OIDC 표준 클레임, epoch 초) */
	private static final String AUTH_TIME = "auth_time";
	private static final String ACCESS = "access";
	private static final String MFA = "mfa";
	private static final String PASSWORD_CHANGE = "pwc";
	private static final String ACCESS_KID = "access-v1";
	private static final String CHALLENGE_KID = "challenge-v1";

	private final SigningKey accessKey;
	private final SigningKey challengeKey;
	private final NimbusJwtEncoder accessEncoder;
	private final NimbusJwtEncoder challengeEncoder;
	private final NimbusJwtDecoder accessDecoder;
	private final NimbusJwtDecoder mfaDecoder;
	private final NimbusJwtDecoder passwordChangeDecoder;
	private final Duration accessTokenTtl;
	private final Clock clock;

	JwtTokenProvider(JwtProperties props, Clock clock) {
		this.clock = clock;
		this.accessTokenTtl = Duration.ofMinutes(props.expirationMinutes());
		this.accessKey = SigningKey.of(ACCESS_KID, props.secret());
		this.challengeKey = SigningKey.of(CHALLENGE_KID, props.challengeSecret());
		this.accessEncoder = encoder(accessKey);
		this.challengeEncoder = encoder(challengeKey);
		// 토큰 종류별 허용 키 묶음(kid → 키). 키 교체 시 이전 kid 를 여기에 남긴다
		Map<String, SigningKey> accessKeys = Map.of(ACCESS_KID, accessKey);
		Map<String, SigningKey> challengeKeys = Map.of(CHALLENGE_KID, challengeKey);
		this.accessDecoder = decoder(accessKeys, ACCESS);
		this.mfaDecoder = decoder(challengeKeys, MFA);
		this.passwordChangeDecoder = decoder(challengeKeys, PASSWORD_CHANGE);
	}

	@Override
	public AccessToken createAccessToken(String userId, @Nullable Integer userType, String deviceIdHash, @Nullable Instant authTime) {
		Instant now = clock.instant();
		Instant expiresAt = now.plus(accessTokenTtl);
		String jti = UUID.randomUUID().toString();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
				.subject(userId)
				.id(jti)
				.audience(List.of(ACCESS))
				.claim(TYP, ACCESS)
				.claim("dvh", deviceIdHash)
				.issuedAt(now)
				.expiresAt(expiresAt);
		if (userType != null) {
			claims.claim("userType", userType);
		}
		if (authTime != null) {
			claims.claim(AUTH_TIME, authTime.getEpochSecond()); // OIDC 표준 클레임(epoch 초)
		}
		String value = sign(accessEncoder, accessKey, claims.build());
		return AccessToken.with()
				.value(value)
				.jti(jti)
				.expiresAt(expiresAt)
				.create();
	}

	@Override
	public Optional<AuthUser> parseAccessToken(String token) {
		return decode(accessDecoder, token).map(jwt -> {
			String subject = jwt.getSubject();
			String jti = jwt.getId();
			Instant exp = jwt.getExpiresAt();
			if (subject == null || jti == null || exp == null) {
				return null;
			}
			String deviceIdHash = jwt.getClaimAsString("dvh");
			Integer userType = intClaim(jwt, "userType");
			return AuthUser.with()
					.userId(subject)
					.deviceIdHash(deviceIdHash)
					.jti(jti)
					.authTime(instantClaim(jwt, AUTH_TIME))
					.expiresAt(exp)
					.role(UserRole.fromCode(userType).orElse(null))
					.create();
		});
	}

	@Override
	public String createMfaToken(String userId, String jti, DeviceInfo d, long ttlSeconds) {
		return createChallenge(MFA, userId, jti, d, ttlSeconds);
	}

	@Override
	public String createPasswordChangeToken(String userId, String jti, DeviceInfo d, long ttlSeconds) {
		return createChallenge(PASSWORD_CHANGE, userId, jti, d, ttlSeconds);
	}

	private String createChallenge(String type, String userId, String jti, DeviceInfo d, long ttlSeconds) {
		Instant now = clock.instant();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
				.subject(userId)
				.id(jti)
				.audience(List.of(type))
				.claim(TYP, type)
				.claim("did", d.getDeviceId())
				.claim("plt", d.getPlatform())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(ttlSeconds));
		// 기기 정보는 토큰에 실어 두어 서버에 별도 저장하지 않는다 (null 값은 제외)
		putIfPresent(claims, "osv", d.getOsVersion());
		putIfPresent(claims, "mdl", d.getDeviceModel());
		putIfPresent(claims, "app", d.getAppVersion());
		return sign(challengeEncoder, challengeKey, claims.build());
	}

	@Override
	public Optional<ChallengeClaims> parseMfaToken(String token) {
		return parseChallenge(mfaDecoder, token);
	}

	@Override
	public Optional<ChallengeClaims> parsePasswordChangeToken(String token) {
		return parseChallenge(passwordChangeDecoder, token);
	}

	private Optional<ChallengeClaims> parseChallenge(NimbusJwtDecoder decoder, String token) {
		return decode(decoder, token).map(jwt -> {
			String subject = jwt.getSubject();
			String jti = jwt.getId();
			String did = jwt.getClaimAsString("did");
			String plt = jwt.getClaimAsString("plt");
			Instant exp = jwt.getExpiresAt();
			if (subject == null || jti == null || did == null || plt == null || exp == null) {
				return null;
			}
			DeviceInfo device = DeviceInfo.of(did, plt, jwt.getClaimAsString("osv"), jwt.getClaimAsString("mdl"), jwt.getClaimAsString("app"));
			LocalDateTime expiresAt = LocalDateTime.ofInstant(exp, clock.getZone());
			return ChallengeClaims.with()
					.userId(subject)
					.jti(jti)
					.device(device)
					.expiresAt(expiresAt)
					.create();
		});
	}

	/** 서명·만료·aud·typ 검증. 어느 하나라도 실패하면 empty (라이브러리 예외를 도메인 표현으로 바꾸는 경계) */
	private static Optional<Jwt> decode(NimbusJwtDecoder decoder, String token) {
		try {
			return Optional.of(decoder.decode(token));
		} catch (JwtException | IllegalArgumentException _) {
			return Optional.empty();
		}
	}

	private static String sign(NimbusJwtEncoder encoder, SigningKey key, JwtClaimsSet claims) {
		JwsHeader header = JwsHeader.with(key.macAlgorithm()).keyId(key.kid()).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	/** 키 하나로만 서명하는 발급기(헤더의 kid·alg 로 이 키를 고른다) */
	private static NimbusJwtEncoder encoder(SigningKey key) {
		OctetSequenceKey jwk = new OctetSequenceKey.Builder(key.secret())
				.keyID(key.kid())
				.algorithm(key.jwsAlgorithm())
				.build();
		return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
	}

	/**
	 * 허용 묶음 안에서 kid 로 키를 고르고(kid 없음·묶음에 없음·알고리즘 불일치 → 실패), 만료(서버 Clock 기준, 오차 0)·aud·typ 을 검증하는 검증기.
	 * Nimbus 기본 클레임 검사(시스템 시계·60초 오차)는 끄고 Spring 검증기로 한 곳에서 한다.
	 */
	private NimbusJwtDecoder decoder(Map<String, SigningKey> allowedKeys, String type) {
		DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
		processor.setJWSKeySelector((header, _) -> keysFor(header, allowedKeys));
		processor.setJWTClaimsSetVerifier((_, _) -> { });
		NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);

		JwtTimestampValidator timestamp = new JwtTimestampValidator(Duration.ZERO);
		timestamp.setClock(clock);
		timestamp.setAllowEmptyExpiryClaim(false);
		JwtClaimValidator<List<String>> audience = new JwtClaimValidator<>("aud", aud -> aud != null && aud.contains(type));
		JwtClaimValidator<String> typ = new JwtClaimValidator<>(TYP, type::equals);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(List.of(timestamp, audience, typ)));
		return decoder;
	}

	/** kid 헤더에 맞는 키(그 키의 알고리즘일 때만). 없으면 빈 목록 → 검증 실패 */
	private static List<SecretKey> keysFor(JWSHeader header, Map<String, SigningKey> allowedKeys) {
		String kid = header.getKeyID();
		SigningKey key = kid == null ? null : allowedKeys.get(kid);
		if (key == null || !key.jwsAlgorithm().equals(header.getAlgorithm())) {
			return List.of();
		}
		return List.of(key.secret());
	}

	/** 숫자 클레임(JSON 숫자는 Long 으로 읽힌다)을 Integer 로. 없거나 숫자가 아니면 null */
	private static @Nullable Integer intClaim(Jwt jwt, String name) {
		return jwt.getClaims().get(name) instanceof Number n ? n.intValue() : null;
	}

	/** epoch 초 숫자 클레임을 Instant 로. 없거나 숫자가 아니면 null(auth_time 이 없던 배포 전 토큰) */
	private static @Nullable Instant instantClaim(Jwt jwt, String name) {
		return jwt.getClaims().get(name) instanceof Number n ? Instant.ofEpochSecond(n.longValue()) : null;
	}

	private static void putIfPresent(JwtClaimsSet.Builder claims, String name, @Nullable String value) {
		if (value != null) {
			claims.claim(name, value);
		}
	}

	/** kid + HMAC 키 + 키 길이로 정한 알고리즘 */
	private record SigningKey(String kid, SecretKey secret, MacAlgorithm macAlgorithm) {

		/** 64바이트 이상 HS512, 48바이트 이상 HS384, 그 외 HS256 (이전 jjwt 의 키 길이 규칙과 같다) */
		static SigningKey of(String kid, String secret) {
			byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
			MacAlgorithm alg = bytes.length >= 64 ? MacAlgorithm.HS512 : bytes.length >= 48 ? MacAlgorithm.HS384 : MacAlgorithm.HS256;
			return new SigningKey(kid, new SecretKeySpec(bytes, alg.getName().replace("HS", "HmacSHA")), alg);
		}

		JWSAlgorithm jwsAlgorithm() {
			return JWSAlgorithm.parse(macAlgorithm.getName());
		}
	}
}
