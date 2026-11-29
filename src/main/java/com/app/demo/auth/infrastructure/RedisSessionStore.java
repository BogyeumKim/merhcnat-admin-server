package com.app.demo.auth.infrastructure;

import com.app.demo.auth.domain.ActiveSession;
import com.app.demo.auth.domain.Session;
import com.app.demo.auth.domain.SessionCheck;
import com.app.demo.auth.domain.SessionStore;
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
 * Redis 세션 저장소. 키 두 종류를 함께 관리한다.
 * <ul>
 *   <li><code>{auth:session}:&lt;userId&gt;</code> (String): Session JSON. TTL = 무활동 만료(토큰 만료를 넘지 않음)</li>
 *   <li><code>{auth:session}:active</code> (Sorted Set): 로그인 중인 사용자 목록. member = userId, score = 무활동 만료 시각(epoch millis).
 *       관리자 화면이 Redis 전체 키를 훑지(KEYS/SCAN) 않고 최근 활동순·페이지 단위로 꺼내기 위한 인덱스다.</li>
 * </ul>
 * 저장·확인·삭제는 각각 Lua 스크립트 한 번(왕복 1회, Redis 안에서 원자적)이라 세션과 목록이 어긋나지 않는다.
 * 세션 키는 무활동이면 Redis 가 스스로 지우지만 목록 원소는 남으므로, 목록을 읽을 때 만료 시각이 지난 원소를 먼저 정리한다.
 * 두 키는 해시 태그 {auth:session} 을 공유해 Redis Cluster 에서도 같은 슬롯이다. 대신 모든 세션이 한 슬롯(노드)에 모이는데,
 * 세션은 사용자당 작은 문자열 1개라 동시접속 수만 명 규모까지 한 노드로 충분하다.
 * Redis 에 접근할 수 없으면 Spring 의 DataAccessException 이 그대로 올라가고 호출자가 인증을 거부한다.
 */
@Component
@RequiredArgsConstructor
class RedisSessionStore implements SessionStore {

	/** Redis Cluster 해시 태그. 중괄호 안({auth:session})만으로 슬롯을 정하므로 세션 키와 목록 키가 항상 같은 슬롯에 놓인다(Lua·MGET 다중 키 조건) */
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

	@Override
	public void save(String userId, Session session, Duration ttl) {
		redis.execute(SAVE, List.of(key(userId), INDEX_KEY),
				jsonMapper.writeValueAsString(session), millis(ttl), expiresAtMillis(ttl), userId);
	}

	@Override
	public SessionCheck checkAndExtend(String userId, String tokenJti, Duration ttl) {
		Long result = redis.execute(CHECK_AND_EXTEND, List.of(key(userId), INDEX_KEY),
				tokenJti, millis(ttl), expiresAtMillis(ttl), userId);
		return toSessionCheck(result);
	}

	@Override
	public void delete(String userId) {
		redis.execute(DELETE, List.of(key(userId), INDEX_KEY), userId);
	}

	@Override
	public SessionCheck deleteIfCurrent(String userId, String tokenJti) {
		Long result = redis.execute(DELETE_IF_CURRENT, List.of(key(userId), INDEX_KEY), tokenJti, userId);
		return toSessionCheck(result);
	}

	/** 만료 원소 정리(ZREMRANGEBYSCORE) → 최근 활동순 페이지(ZREVRANGEBYSCORE WITHSCORES) → 세션 상세(MGET). 왕복 3회 */
	@Override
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

	@Override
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

	/** 목록 점수(epoch millis). 현재 시각의 millis 는 2^53 보다 작아 double 로 정확히 표현된다 */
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
