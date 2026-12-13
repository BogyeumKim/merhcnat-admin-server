package com.korpay.merchant.auth.infrastructure.redis;

import com.korpay.merchant.auth.domain.model.ActiveSession;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.auth.domain.model.SessionCheck;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 로그인 세션 저장소(Redis). 키 두 개를 Lua 한 번(원자적)으로 함께 바꿔 세션과 목록이 어긋나지 않는다.
 * <ul>
 *   <li><code>{auth:session}:&lt;userId&gt;</code>: Session JSON, TTL = 무활동 만료(토큰 만료를 넘지 않음)</li>
 *   <li><code>{auth:session}:active</code>: 로그인 중 목록(ZSET, score = 무활동 만료 epoch ms). 관리자 화면이 KEYS/SCAN 없이 쓰는 인덱스.
 *       만료된 원소는 목록을 읽을 때 정리한다</li>
 * </ul>
 * 해시 태그 {auth:session} 로 두 키를 같은 Cluster 슬롯에 둔다(세션은 작은 문자열이라 수만 명까지 한 노드로 충분).
 * Redis 장애는 DataAccessException 그대로 올리고 호출자가 인증을 거부한다.
 */
@Component
@RequiredArgsConstructor
public class SessionStore {

	/** Cluster 해시 태그: 세션 키와 목록 키를 같은 슬롯에(Lua·MGET 다중 키 조건). 이름을 바꿔도 태그는 유지 */
	private static final String HASH_TAG = "{auth:session}";
	private static final String KEY_PREFIX = HASH_TAG + ":";
	private static final String INDEX_KEY = HASH_TAG + ":active";

	/**
	 * 세션 저장 + 목록 등록.
	 * KEYS[1] = 세션 키, KEYS[2] = 목록 키 / ARGV[1] = Session JSON, ARGV[2] = TTL(ms), ARGV[3] = 만료 시각(epoch ms), ARGV[4] = userId
	 */
	private static final RedisScript<Long> SAVE = RedisScript.of("""
			redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
			redis.call('ZADD', KEYS[2], ARGV[3], ARGV[4])
			return 1
			""", Long.class);

	/**
	 * 세션 확인 + 연장. 반환값 0 = 세션 없음(목록에서도 뺌), 1 = 현재 세션(연장함), 2 = 다른 jti(연장 안 함).
	 * KEYS[1] = 세션 키, KEYS[2] = 목록 키 / ARGV[1] = 요청 토큰 jti, ARGV[2] = TTL(ms), ARGV[3] = 새 만료 시각(epoch ms), ARGV[4] = userId
	 */
	private static final RedisScript<Long> CHECK_AND_EXTEND = RedisScript.of("""
			local value = redis.call('GET', KEYS[1])
			if not value then
			  redis.call('ZREM', KEYS[2], ARGV[4])        -- 무활동으로 사라진 세션의 흔적 정리
			  return 0
			end
			if cjson.decode(value)['jti'] ~= ARGV[1] then
			  return 2                                    -- 교체된 옛 토큰: 연장하지 않는다
			end
			redis.call('PEXPIRE', KEYS[1], ARGV[2])
			redis.call('ZADD', KEYS[2], ARGV[3], ARGV[4]) -- 목록의 만료 시각도 같이 늦춘다
			return 1
			""", Long.class);

	/** 세션 삭제 + 목록에서 제거. KEYS[1] = 세션 키, KEYS[2] = 목록 키 / ARGV[1] = userId */
	private static final RedisScript<Long> DELETE = RedisScript.of("""
			redis.call('DEL', KEYS[1])
			redis.call('ZREM', KEYS[2], ARGV[1])
			return 1
			""", Long.class);

	/**
	 * 본인 로그아웃: 세션의 jti 가 요청 토큰의 jti 와 같을 때만 삭제한다(교체된 옛 토큰으로 새 기기 세션을 지우지 못하게).
	 * 반환값 0 = 세션 없음, 1 = 현재 세션(삭제함), 2 = 다른 jti(지우지 않음).
	 * KEYS[1] = 세션 키, KEYS[2] = 목록 키 / ARGV[1] = 요청 토큰 jti, ARGV[2] = userId
	 */
	private static final RedisScript<Long> DELETE_IF_CURRENT = RedisScript.of("""
			local value = redis.call('GET', KEYS[1])
			if not value then
			  redis.call('ZREM', KEYS[2], ARGV[2])        -- 무활동으로 사라진 세션의 흔적 정리
			  return 0
			end
			if cjson.decode(value)['jti'] ~= ARGV[1] then
			  return 2                                    -- 다른 기기의 새 세션: 지우지 않는다
			end
			redis.call('DEL', KEYS[1])
			redis.call('ZREM', KEYS[2], ARGV[2])
			return 1
			""", Long.class);

	private final StringRedisTemplate redis;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	/** 세션을 저장하고 목록에 올린다. 같은 사용자의 기존 세션은 한 번의 쓰기로 덮어써진다(원자적 교체). */
	public void save(String userId, Session session, Duration ttl) {
		redis.execute(SAVE, List.of(key(userId), INDEX_KEY),
				jsonMapper.writeValueAsString(session), millis(ttl), expiresAtMillis(ttl), userId);
	}

	/**
	 * 세션 jti 가 tokenJti 와 같을 때만 무활동 만료를 ttl 뒤로 늦춘다(목록 점수도 함께, 왕복 1번).
	 * 교체된 옛 토큰은 연장하지 못하고, 세션이 없으면 만들지 않는다(목록에 남은 흔적은 지운다).
	 */
	public SessionCheck checkAndExtend(String userId, String tokenJti, Duration ttl) {
		Long result = redis.execute(CHECK_AND_EXTEND, List.of(key(userId), INDEX_KEY),
				tokenJti, millis(ttl), expiresAtMillis(ttl), userId);
		return toSessionCheck(result);
	}

	/** 세션을 지우고 목록에서도 뺀다. 이후 그 사용자의 토큰은 SESSION_EXPIRED */
	public void delete(String userId) {
		redis.execute(DELETE, List.of(key(userId), INDEX_KEY), userId);
	}

	/** 본인 로그아웃: 세션 jti 가 같을 때만 지운다(왕복 1번). CURRENT 지움 / MISSING 없음 / REPLACED 다른 로그인이라 둠 */
	public SessionCheck deleteIfCurrent(String userId, String tokenJti) {
		Long result = redis.execute(DELETE_IF_CURRENT, List.of(key(userId), INDEX_KEY), tokenJti, userId);
		return toSessionCheck(result);
	}

	/** 로그인 중인 세션을 최근 활동순으로 offset 부터 limit 개. 만료 원소 정리(ZREMRANGEBYSCORE) → 페이지(ZREVRANGEBYSCORE WITHSCORES) → 상세(MGET), 왕복 3회 */
	public List<ActiveSession> activeSessions(int offset, int limit) {
		double now = nowScore();
		redis.opsForZSet().removeRangeByScore(INDEX_KEY, Double.NEGATIVE_INFINITY, now);
		Set<TypedTuple<String>> page = redis.opsForZSet()
				.reverseRangeByScoreWithScores(INDEX_KEY, now, Double.POSITIVE_INFINITY, offset, limit);
		if (page == null || page.isEmpty()) {
			return List.of();
		}
		List<TypedTuple<String>> entries = new ArrayList<>(page);
		List<String> keys = entries.stream().map(e -> key(String.valueOf(e.getValue()))).toList();
		List<String> jsons = redis.opsForValue().multiGet(keys);
		List<ActiveSession> result = new ArrayList<>(entries.size());
		for (int i = 0; i < entries.size(); i++) {
			String json = jsons == null ? null : jsons.get(i);
			if (json == null) {
				continue; // 목록을 읽는 사이 만료·삭제된 세션
			}
			result.add(toActiveSession(entries.get(i), jsonMapper.readValue(json, Session.class)));
		}
		return result;
	}

	/** 로그인 중인 세션 수 */
	public long countActive() {
		Long count = redis.opsForZSet().count(INDEX_KEY, nowScore(), Double.POSITIVE_INFINITY);
		return count == null ? 0 : count;
	}

	/** Lua 반환값(0 없음 / 1 현재 / 2 다른 jti) → 결과 */
	private static SessionCheck toSessionCheck(@Nullable Long result) {
		if (result == null || result == 0) {
			return SessionCheck.MISSING;
		}
		return result == 1 ? SessionCheck.CURRENT : SessionCheck.REPLACED;
	}

	private static ActiveSession toActiveSession(TypedTuple<String> entry, Session session) {
		Double score = entry.getScore();
		long expiresAt = score == null ? 0 : score.longValue();
		return ActiveSession.with()
				.userId(String.valueOf(entry.getValue()))
				.idleExpiresAt(Instant.ofEpochMilli(expiresAt))
				.deviceIdHash(session.getDeviceIdHash())
				.issuedAt(session.getIssuedAt())
				.create();
	}

	/** 목록 점수(epoch ms). 2^53 미만이라 double 로 정확하다 */
	private double nowScore() {
		return (double) clock.millis();
	}

	private String expiresAtMillis(Duration ttl) {
		return String.valueOf(clock.millis() + ttl.toMillis());
	}

	private static String millis(Duration ttl) {
		return String.valueOf(ttl.toMillis());
	}

	private static String key(String userId) {
		return KEY_PREFIX + userId;
	}
}
