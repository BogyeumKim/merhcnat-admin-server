package com.korpay.merchant.auth.api;

import com.korpay.merchant.auth.api.dto.LogoutResponse;
import com.korpay.merchant.auth.application.SessionService;
import com.korpay.merchant.support.security.AuthUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 로그아웃 API. Authorization: Bearer 의 토큰이 현재 세션이면 서버 세션(Redis)을 지운다.
 * 항상 200 {@code {"loggedOut": true}} (멱등: 토큰 없음·무효·만료·이미 다른 기기로 교체된 토큰도 성공, 새 기기의 세션은 지우지 않는다).
 * Redis 에 접근할 수 없으면 503 SESSION_STORE_UNAVAILABLE(SecurityConfig).
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class LogoutController {

	private final SessionService sessionService;

	/** 본문 없는 POST. user 는 현재 세션의 토큰일 때만 있다(그 밖에는 null) */
	@PostMapping("/api/auth/logout")
	public LogoutResponse logout(@AuthenticationPrincipal @Nullable AuthUser user) {
		log.info("Logout received");

		sessionService.logout(user);

		return LogoutResponse.success();
	}
}
