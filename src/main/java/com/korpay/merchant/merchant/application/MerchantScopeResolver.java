package com.korpay.merchant.merchant.application;

import com.korpay.merchant.merchant.domain.model.MerchantScope;
import com.korpay.merchant.support.security.UserRole;
import com.korpay.merchant.user.application.UserScopeService;
import com.korpay.merchant.user.domain.model.UserScopeIds;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * 로그인 사용자의 가맹점 범위(역할 + 범위 ID). 요청마다 user 맥락(UserScopeService)에서 읽는다(토큰에 싣지 않아 변경이 바로 반영).
 * 역할이 없거나 범위 ID 가 비면 범위 없음 → 조회 결과는 항상 비어 있다(기존 MMS 의 AND 1=2).
 */
@Component
@RequiredArgsConstructor
class MerchantScopeResolver {

	private final UserScopeService userScopes;

	Optional<MerchantScope> scopeOf(String userId) {
		return userScopes.scopeIdsOf(userId).flatMap(MerchantScopeResolver::toScope);
	}

	private static Optional<MerchantScope> toScope(UserScopeIds ids) {
		return UserRole.fromCode(ids.getUserType())
				.flatMap(role -> nonBlank(scopeIdFor(role, ids)).map(id -> MerchantScope.of(role, id)));
	}

	/** 역할마다 쓰는 범위 ID 컬럼(VGRP 는 vid 에 group_vid.group_id 가 들어 있다) */
	private static @Nullable String scopeIdFor(UserRole role, UserScopeIds ids) {
		return switch (role) {
			case CO_NO -> ids.getCono();
			case MID -> ids.getMid();
			case GID -> ids.getGid();
			case L3_VID, L2_VID, L1_VID, VGRP -> ids.getVid();
		};
	}

	private static Optional<String> nonBlank(@Nullable String value) {
		return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.trim());
	}
}
