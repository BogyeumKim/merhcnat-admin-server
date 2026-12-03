package com.app.demo.auth.domain;

import com.app.demo.global.security.AuthUser;
import com.app.demo.user.domain.DeviceInfo;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** 토큰 발급·검증. access(로그인 완료)·mfa(2단계 인증)·pwc(비밀번호 변경 단계)는 서로 대체되지 않는다. */
public interface TokenProvider {

	/**
	 * Access-Token 발급(토큰마다 새 jti). 기기는 ID 원문 대신 해시(dvh)만 싣는다.
	 *
	 * @param authTime 2단계 인증 완료 시각(OIDC auth_time). 로그인 완료 때 정하고 비밀번호 변경 재발급은 이어받는다. null 이면 생략
	 */
	AccessToken createAccessToken(String userId, @Nullable Integer userType, String deviceIdHash, @Nullable Instant authTime);

	/** Access-Token 검증(서명·만료·종류·jti). 틀리면 empty. 세션 확인은 호출자가 한다 */
	Optional<AuthUser> parseAccessToken(String token);

	/** 2단계 인증 챌린지 토큰. jti 는 user_info.mfa_jti 로 일회용·최신 1개만 유효, ttlSeconds 는 절대 상한 */
	String createMfaToken(String userId, String jti, DeviceInfo device, long ttlSeconds);

	/** 비밀번호 변경(임시·만료) 챌린지 토큰. jti 는 user_info.mfa_jti 로 일회용 */
	String createPasswordChangeToken(String userId, String jti, DeviceInfo device, long ttlSeconds);

	/** 비밀번호 변경 챌린지 토큰 검증. 틀리거나 다른 종류면 empty */
	Optional<ChallengeClaims> parsePasswordChangeToken(String token);

	/** 2단계 인증 챌린지 토큰 검증. 틀리거나 다른 종류면 empty */
	Optional<ChallengeClaims> parseMfaToken(String token);
}
