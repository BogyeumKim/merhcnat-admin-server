package com.app.demo.auth.domain;

import java.time.Duration;
import java.util.List;

/**
 * 로그인 세션 저장소 포트 (구현: Redis). 저장소에 접근할 수 없으면 구현체가 예외를 던지고, 호출자는 인증을 거부한다(fail-closed).
 * 세션과 함께 "로그인 중인 사용자 목록"(관리자 화면용 인덱스)도 같이 관리한다.
 */
public interface SessionStore {

	/** 세션을 저장하고 목록에 올린다. 같은 사용자의 기존 세션은 한 번의 쓰기로 덮어써진다(원자적 교체). */
	void save(String userId, Session session, Duration ttl);

	/**
	 * 세션의 jti 가 tokenJti 와 같을 때만 만료를 ttl 뒤로 늦춘다(무활동 타임아웃 연장, 목록의 만료 시각도 함께). 저장소 왕복 1번으로 처리한다.
	 * 교체된 옛 토큰으로는 새 세션의 만료를 늘릴 수 없고, 세션이 없으면 아무것도 만들지 않는다(목록에 남은 흔적은 지운다).
	 */
	SessionCheck checkAndExtend(String userId, String tokenJti, Duration ttl);

	/** 세션을 지우고 목록에서도 뺀다. 이후 그 사용자의 토큰은 SESSION_EXPIRED */
	void delete(String userId);

	/**
	 * 세션의 jti 가 tokenJti 와 같을 때만 세션을 지우고 목록에서도 뺀다(본인 로그아웃). 저장소 왕복 1번.
	 *
	 * @return CURRENT: 지웠다 / MISSING: 세션 없음 / REPLACED: 다른 로그인의 세션이라 지우지 않았다
	 */
	SessionCheck deleteIfCurrent(String userId, String tokenJti);

	/** 로그인 중인 세션을 최근 활동순으로 offset 부터 limit 개 (만료된 목록 원소는 먼저 정리한다) */
	List<ActiveSession> activeSessions(int offset, int limit);

	/** 로그인 중인 세션 수 */
	long countActive();
}
