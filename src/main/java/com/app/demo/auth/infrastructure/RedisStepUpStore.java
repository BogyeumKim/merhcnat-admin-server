package com.app.demo.auth.infrastructure;

import com.app.demo.auth.domain.StepUpPurpose;
import com.app.demo.auth.domain.StepUpSession;
import com.app.demo.auth.domain.StepUpStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 본인 확인(step-up) 저장소(Redis). 키는 모두 세션 jti 에 묶이고 한 명령에 한 키만 다룬다(Cluster 슬롯 무관).
 * <ul>
 *   <li>{@code auth:stepup:{jti}} = 진행 중인 본인 확인 JSON (SET EX)</li>
 *   <li>{@code auth:stepup:sends:{jti}} = 이 세션의 발송 횟수 (INCR, 토큰 만료 시각까지)</li>
 *   <li>{@code auth:stepup:ok:{jti}:{purpose}} = 성공 표시 (SET EX, GETDEL 로 한 번 소진, 용도마다 키가 다름)</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
class RedisStepUpStore implements StepUpStore {

	private static final String SESSION_PREFIX = "auth:stepup:";
	private static final String SENDS_PREFIX = "auth:stepup:sends:";
	private static final String VERIFIED_PREFIX = "auth:stepup:ok:";

	private final StringRedisTemplate redis;
	private final JsonMapper jsonMapper;

	@Override
	public void save(String sessionJti, StepUpSession session, Duration ttl) {
		redis.opsForValue().set(SESSION_PREFIX + sessionJti, jsonMapper.writeValueAsString(session), ttl);
	}

	@Override
	public Optional<StepUpSession> find(String sessionJti) {
		String json = redis.opsForValue().get(SESSION_PREFIX + sessionJti);
		return Optional.ofNullable(json).map(value -> jsonMapper.readValue(value, StepUpSession.class));
	}

	@Override
	public void delete(String sessionJti) {
		redis.delete(SESSION_PREFIX + sessionJti);
	}

	@Override
	public long incrementSends(String sessionJti, Instant sessionExpiresAt) {
		String key = SENDS_PREFIX + sessionJti;
		Long count = Objects.requireNonNull(redis.opsForValue().increment(key), "INCR 결과 없음(파이프라인·트랜잭션 아님)");
		redis.expireAt(key, sessionExpiresAt); // 매번 같은 시각으로 맞춰 만료 없는 키가 남지 않게 한다
		return count;
	}

	@Override
	public void markVerified(String sessionJti, StepUpPurpose purpose, Duration ttl) {
		redis.opsForValue().set(verifiedKey(sessionJti, purpose), purpose.name(), ttl);
	}

	@Override
	public boolean consumeVerified(String sessionJti, StepUpPurpose purpose) {
		return purpose.name().equals(redis.opsForValue().getAndDelete(verifiedKey(sessionJti, purpose)));
	}

	private static String verifiedKey(String sessionJti, StepUpPurpose purpose) {
		return VERIFIED_PREFIX + sessionJti + ":" + purpose.name();
	}
}
