package com.app.demo.auth.domain;

import java.time.Duration;
import java.util.List;

/**
 * 로그인 세션 저장소(구현 Redis): 사용자당 세션 1개 + 로그인 중인 사용자 목록(관리자용 인덱스).
 * 저장소 장애는 예외로 올리고 호출자가 인증을 거부한다(fail-closed).
 */
public interface SessionStore {

	/** 세션을 저장하고 목록에 올린다. 같은 사용자의 기존 세션은 한 번의 쓰기로 덮어써진다(원자적 교체). */
	void save(String userId, Session session, Duration ttl);

	/**
	 * 세션 jti 가 tokenJti 와 같을 때만 무활동 만료를 ttl 뒤로 늦춘다(목록 점수도 함께, 왕복 1번).
	 * 교체된 옛 토큰은 연장하지 못하고, 세션이 없으면 만들지 않는다(목록에 남은 흔적은 지운다).
	 */
	SessionCheck checkAndExtend(String userId, String tokenJti, Duration ttl);

	/** 세션을 지우고 목록에서도 뺀다. 이후 그 사용자의 토큰은 SESSION_EXPIRED */
	void delete(String userId);

	/** 본인 로그아웃: 세션 jti 가 같을 때만 지운다(왕복 1번). CURRENT 지움 / MISSING 없음 / REPLACED 다른 로그인이라 둠 */
	SessionCheck deleteIfCurrent(String userId, String tokenJti);

	/** 로그인 중인 세션을 최근 활동순으로 offset 부터 limit 개 (만료된 목록 원소는 먼저 정리한다) */
	List<ActiveSession> activeSessions(int offset, int limit);

	/** 로그인 중인 세션 수 */
	long countActive();
}
