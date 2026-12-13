package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.model.ActiveSession;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.auth.domain.model.SessionCheck;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.AuthUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 사용자당 하나의 로그인 세션(최신 Access-Token 1개만 유효) 관리.
 * <ul>
 *   <li>로그인 최종 성공: 새 토큰의 jti 로 세션을 저장 → 다른 기기(또는 이전) 토큰은 즉시 무효</li>
 *   <li>보호된 요청: 토큰의 jti 가 세션과 같아야 통과하고, 통과할 때만 무활동 만료를 연장한다(교체된 옛 토큰은 연장하지 못한다)</li>
 *   <li>비밀번호 변경: 같은 기기로 새 토큰을 발급해 세션을 교체 → 이전 토큰은 SESSION_REPLACED</li>
 *   <li>본인 로그아웃: 요청 토큰이 현재 세션일 때만 삭제 → 그 토큰은 SESSION_EXPIRED (교체된 옛 토큰으로는 새 세션을 지우지 못한다)</li>
 *   <li>계정 잠금: 세션 삭제 → 기존 토큰은 SESSION_EXPIRED</li>
 *   <li>관리자: 로그인 중인 세션 목록·수 조회, 강제 로그아웃(세션 삭제 → SESSION_EXPIRED)</li>
 * </ul>
 * 무활동 만료는 auth.session-idle-minutes 이고, Access-Token 만료 시각(jwt.expiration-minutes)을 넘겨 연장하지 않는다.
 * 절대 상한을 바꾸려면 jwt.expiration-minutes 설정만 바꾸면 된다.
 */
@Service
@RequiredArgsConstructor
public class SessionService {

	/** 감사 로그 결과: 세션을 지웠다 / 지울 세션이 없었다(이미 만료·교체·토큰 없음) */
	private static final String LOGGED_OUT = "LOGGED_OUT";
	private static final String LOGOUT_NO_SESSION = "NO_SESSION";

	private final SessionStore store;
	private final AuthProperties authProps;
	private final Clock clock;

	/** 로그인 최종 성공 시 세션 시작(기존 세션 교체) */
	void start(String userId, AccessToken token, String deviceIdHash) {
		Instant now = clock.instant();
		Session session = Session.with()
				.jti(token.getJti())
				.deviceIdHash(deviceIdHash)
				.issuedAt(now)
				.create();
		Duration ttl = ttlUntil(token.getExpiresAt(), now);
		store.save(userId, session, ttl);
	}

	/**
	 * 요청에 쓰인 토큰이 현재 세션의 토큰인지 확인하고, 맞으면 무활동 만료를 연장한다(저장소 왕복 1번).
	 *
	 * @return CURRENT: 통과 / MISSING: 세션 없음(→ 401 SESSION_EXPIRED) / REPLACED: 다른 로그인으로 교체됨(→ 401 SESSION_REPLACED)
	 */
	public SessionCheck verify(AuthUser user) {
		Duration ttl = ttlUntil(user.getExpiresAt(), clock.instant());
		return store.checkAndExtend(user.getUserId(), user.getJti(), ttl);
	}

	/**
	 * 본인 로그아웃(POST /api/auth/logout). 멱등: 지울 세션이 없어도 성공이다.
	 * user 는 JWT 필터가 "현재 세션의 토큰"으로 확인한 경우에만 있다. 없으면(토큰 없음·무효·만료·세션 없음·다른 기기로 교체됨)
	 * 지울 세션이 없거나 지우면 안 되는 세션(새 기기)이므로 아무것도 하지 않는다.
	 * 관리자 강제 로그아웃({@link #forceLogout})과 달리 jti 가 같을 때만 지운다(필터 확인과 삭제 사이에 새 로그인이 끼어든 경우 대비).
	 */
	public void logout(@Nullable AuthUser user) {
		if (user == null) {
			AuthAuditContext.result(LOGOUT_NO_SESSION);
			return;
		}
		SessionCheck deleted = store.deleteIfCurrent(user.getUserId(), user.getJti());
		AuthAuditContext.result(deleted == SessionCheck.CURRENT ? LOGGED_OUT : LOGOUT_NO_SESSION);
	}

	/** 세션 종료(계정 잠금 등). 이후 기존 토큰은 SESSION_EXPIRED */
	void end(String userId) {
		store.delete(userId);
	}

	// ── 관리자 시스템용 (내부 관리자 API 는 추후. 앱 계약 변화 없음) ──

	/** 로그인 중인 세션 목록(최근 활동순). page 는 0 부터 */
	public List<ActiveSession> activeSessions(int page, int size) {
		return store.activeSessions(page * size, size);
	}

	/** 로그인 중인 세션 수 */
	public long countActive() {
		return store.countActive();
	}

	/** 관리자 강제 로그아웃: 토큰과 무관하게 세션을 지운다(다음 요청 401 SESSION_EXPIRED) */
	public void forceLogout(String userId) {
		end(userId);
	}

	/** min(무활동 만료, 토큰 남은 수명). 최소 1초 */
	private Duration ttlUntil(Instant tokenExpiresAt, Instant now) {
		Duration idle = Duration.ofMinutes(authProps.getSessionIdleMinutes());
		Duration remaining = Duration.between(now, tokenExpiresAt);
		Duration ttl = remaining.compareTo(idle) < 0 ? remaining : idle;
		return ttl.isNegative() || ttl.isZero() ? Duration.ofSeconds(1) : ttl;
	}
}
