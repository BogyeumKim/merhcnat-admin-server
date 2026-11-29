package com.app.demo.auth.infrastructure;

import com.app.demo.auth.config.JwtProperties;
import com.app.demo.auth.domain.AccessToken;
import com.app.demo.auth.domain.ChallengeClaims;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.global.security.AuthUser;
import com.app.demo.global.security.UserRole;
import com.app.demo.user.domain.DeviceInfo;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.Locator;
import io.jsonwebtoken.LocatorAdapter;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * JWT(HS256) 기반 {@link TokenProvider} 구현. 세 종류를 발급하며 서로 대체할 수 없다.
 * <ul>
 *   <li>access: 로그인 완료 후 Authorization: Bearer 로 쓰는 토큰 (access 키, aud=access)</li>
 *   <li>mfa   : id/pw 통과 후 OTP 단계에서만 쓰는 챌린지 토큰 (challenge 키, aud=mfa)</li>
 *   <li>pwc   : 비밀번호 변경 단계에서만 쓰는 챌린지 토큰 (challenge 키, aud=pwc)</li>
 * </ul>
 * 검증 시 서명 키·aud·typ 이 모두 기대값이어야 한다. 서명 키는 kid 헤더로 고르되(키 교체 대비), 토큰 종류마다 허용한 키 묶음
 * 안에서만 찾는다: access 는 access 키만, 챌린지는 챌린지 키만. 그래야 한쪽 키가 유출돼도 다른 종류의 토큰을 위조할 수 없다.
 * 키를 교체할 때는 새 kid(예: access-v2)로 서명하고, 기존 토큰이 만료될 때까지 이전 kid 도 묶음에 남겨 둔다.
 * Access-Token 에는 기기 ID 원문 대신 SHA-256 해시(dvh)만 싣는다. 챌린지 토큰은 기기 등록에 필요한 기기 정보를
 * 원문으로 싣지만 수명이 짧고(최대 15분) 로그인 완료 전에만 쓰인다.
 */
@Component
class JwtTokenProvider implements TokenProvider {

	private static final String TYP = "typ";
	private static final String ACCESS = "access";
	private static final String MFA = "mfa";
	private static final String PASSWORD_CHANGE = "pwc";
	private static final String ACCESS_KID = "access-v1";
	private static final String CHALLENGE_KID = "challenge-v1";

	private final SecretKey accessKey;
	private final SecretKey challengeKey;
	/** access 토큰 검증에 쓸 수 있는 키(kid → 키) */
	private final Map<String, SecretKey> accessKeys;
	/** 챌린지 토큰(mfa·pwc) 검증에 쓸 수 있는 키(kid → 키) */
	private final Map<String, SecretKey> challengeKeys;
	private final Duration accessTokenTtl;
	private final Clock clock;

	JwtTokenProvider(JwtProperties props, Clock clock) {
		this.accessKey = Keys.hmacShaKeyFor(props.secret().getBytes(StandardCharsets.UTF_8));
		this.challengeKey = Keys.hmacShaKeyFor(props.challengeSecret().getBytes(StandardCharsets.UTF_8));
		this.accessKeys = Map.of(ACCESS_KID, accessKey);
		this.challengeKeys = Map.of(CHALLENGE_KID, challengeKey);
		this.accessTokenTtl = Duration.ofMinutes(props.expirationMinutes());
		this.clock = clock;
	}

	@Override
	public AccessToken createAccessToken(String userId, @Nullable Integer userType, String deviceIdHash) {
		Instant now = clock.instant();
		Instant expiresAt = now.plus(accessTokenTtl);
		String jti = UUID.randomUUID().toString();
		JwtBuilder b = Jwts.builder()
				.header().keyId(ACCESS_KID).and()
				.subject(userId)
				.id(jti)
				.audience().add(ACCESS).and()
				.claim(TYP, ACCESS)
				.claim("dvh", deviceIdHash)
				.issuedAt(Date.from(now))
				.expiration(Date.from(expiresAt));
		if (userType != null) {
			b.claim("userType", userType);
		}
		String value = b.signWith(accessKey).compact();
		return AccessToken.with()
				.value(value)
				.jti(jti)
				.expiresAt(expiresAt)
				.create();
	}

	@Override
	public Optional<AuthUser> parseAccessToken(String token) {
		return parse(token, accessKeys, ACCESS).map(c -> {
			String subject = c.getSubject();
			String jti = c.getId();
			Date exp = c.getExpiration();
			if (subject == null || jti == null || exp == null) {
				return null;
			}
			String deviceIdHash = c.get("dvh", String.class);
			Integer userType = c.get("userType", Integer.class);
			return AuthUser.with()
					.userId(subject)
					.deviceIdHash(deviceIdHash)
					.jti(jti)
					.expiresAt(exp.toInstant())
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
		JwtBuilder b = Jwts.builder()
				.header().keyId(CHALLENGE_KID).and()
				.subject(userId)
				.id(jti)
				.audience().add(type).and()
				.claim(TYP, type)
				.claim("did", d.getDeviceId())
				.claim("plt", d.getPlatform())
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plusSeconds(ttlSeconds)));
		// 기기 정보는 토큰에 실어 두어 서버에 별도 저장하지 않는다 (null 값은 제외)
		putIfPresent(b, "osv", d.getOsVersion());
		putIfPresent(b, "mdl", d.getDeviceModel());
		putIfPresent(b, "app", d.getAppVersion());
		return b.signWith(challengeKey).compact();
	}

	@Override
	public Optional<ChallengeClaims> parseMfaToken(String token) {
		return parseChallenge(token, MFA);
	}

	@Override
	public Optional<ChallengeClaims> parsePasswordChangeToken(String token) {
		return parseChallenge(token, PASSWORD_CHANGE);
	}

	private Optional<ChallengeClaims> parseChallenge(String token, String type) {
		return parse(token, challengeKeys, type).map(c -> {
			String subject = c.getSubject();
			String jti = c.getId();
			String did = c.get("did", String.class);
			String plt = c.get("plt", String.class);
			Date exp = c.getExpiration();
			if (subject == null || jti == null || did == null || plt == null || exp == null) {
				return null;
			}
			String osVersion = c.get("osv", String.class);
			String deviceModel = c.get("mdl", String.class);
			String appVersion = c.get("app", String.class);
			DeviceInfo device = DeviceInfo.of(did, plt, osVersion, deviceModel, appVersion);
			LocalDateTime expiresAt = LocalDateTime.ofInstant(exp.toInstant(), clock.getZone());
			return ChallengeClaims.with()
					.userId(subject)
					.jti(jti)
					.device(device)
					.expiresAt(expiresAt)
					.create();
		});
	}

	/** 서명(kid 로 고른 허용 키)·만료·aud 를 검증하고, typ 까지 기대값일 때만 클레임을 돌려준다. */
	private Optional<Claims> parse(String token, Map<String, SecretKey> allowedKeys, String type) {
		try {
			Claims claims = Jwts.parser()
					.keyLocator(keyByKid(allowedKeys))
					.requireAudience(type)
					.clock(() -> Date.from(clock.instant()))
					.build()
					.parseSignedClaims(token)
					.getPayload();
			return type.equals(claims.get(TYP, String.class)) ? Optional.of(claims) : Optional.empty();
		} catch (JwtException | IllegalArgumentException _) {
			return Optional.empty();
		}
	}

	/** kid 헤더에 맞는 키를 허용 묶음에서 찾는다. kid 가 없거나 묶음에 없으면 검증 실패 */
	private static Locator<Key> keyByKid(Map<String, SecretKey> allowedKeys) {
		return new LocatorAdapter<>() {
			@Override
			protected Key locate(JwsHeader header) {
				SecretKey key = header.getKeyId() == null ? null : allowedKeys.get(header.getKeyId());
				if (key == null) {
					throw new UnsupportedJwtException("허용되지 않은 kid");
				}
				return key;
			}
		};
	}

	private static void putIfPresent(JwtBuilder b, String name, @Nullable String value) {
		if (value != null) {
			b.claim(name, value);
		}
	}
}
