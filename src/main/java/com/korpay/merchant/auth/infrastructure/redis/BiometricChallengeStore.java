package com.korpay.merchant.auth.infrastructure.redis;

import com.korpay.merchant.auth.domain.model.BiometricChallenge;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Redis 생체 챌린지 저장소. key = {@code auth:bio:chal:{challengeId}}, value = 챌린지 JSON.
 * 저장은 {@code SET key value EX ttl}, 소진은 {@code GETDEL key} 한 번이라 같은 챌린지는 한 요청만 꺼낼 수 있다.
 */
@Component
@RequiredArgsConstructor
public class BiometricChallengeStore {

	private static final String KEY_PREFIX = "auth:bio:chal:";

	private final StringRedisTemplate redis;
	private final JsonMapper jsonMapper;

	public void save(BiometricChallenge challenge, Duration ttl) {
		redis.opsForValue().set(key(challenge.getChallengeId()), jsonMapper.writeValueAsString(challenge), ttl);
	}

	/** 챌린지를 꺼내면서 지운다(원자적, 한 번만 성공). 없거나 만료됐으면 empty */
	public Optional<BiometricChallenge> consume(String challengeId) {
		String json = redis.opsForValue().getAndDelete(key(challengeId));
		return Optional.ofNullable(json).map(value -> jsonMapper.readValue(value, BiometricChallenge.class));
	}

	private static String key(String challengeId) {
		return KEY_PREFIX + challengeId;
	}
}
