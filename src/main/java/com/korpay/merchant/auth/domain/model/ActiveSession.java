package com.korpay.merchant.auth.domain.model;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 관리자 세션 목록의 한 줄: 지금 로그인 중인 사용자와 그 세션 정보 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ActiveSession {

	private final String userId;

	/** 이 시각까지 요청이 없으면 세션이 끝난다(무활동 만료). 요청이 올 때마다 늦춰진다 */
	private final Instant idleExpiresAt;

	/** 로그인한 기기 ID 의 SHA-256 hex */
	private final @Nullable String deviceIdHash;

	/** 로그인 완료 시각 */
	private final Instant issuedAt;
}
