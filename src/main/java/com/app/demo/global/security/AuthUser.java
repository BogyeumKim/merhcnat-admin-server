package com.app.demo.global.security;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** Access-Token 검증으로 확인된 인증 사용자. 컨트롤러에서 {@code @AuthenticationPrincipal} 로 받는다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AuthUser {

	private final String userId;

	/** 토큰을 발급받은 기기 ID 의 SHA-256 hex. 토큰에는 기기 ID 원문을 싣지 않는다 */
	private final @Nullable String deviceIdHash;

	/** 토큰 고유 ID. 로그인 세션(Redis)의 jti 와 같아야 유효하다 */
	private final String jti;

	/** 토큰 발급 시각(iat). 토큰은 로그인 완료·비밀번호 변경 때만 발급하므로 마지막 인증 시각이다(recent-auth 판정) */
	private final Instant issuedAt;

	/** 토큰 만료 시각 */
	private final Instant expiresAt;

	/** 업무 역할(토큰의 userType 클레임). 사용 중지(10)·미정의·없음이면 null → 업무 API 403 */
	private final @Nullable UserRole role;

	public Optional<UserRole> role() {
		return Optional.ofNullable(role);
	}

	/** 인증 객체에 넣을 권한 이름 목록(역할이 없으면 빈 목록) */
	public List<String> authorities() {
		return role().map(r -> List.of(r.authority())).orElse(List.of());
	}
}
