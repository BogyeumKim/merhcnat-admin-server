package com.korpay.merchant.auth.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis nonce 저장소. key = {@code auth:integrity:nonce:{nonce}}, value = 기기 ID 해시.
 * 저장은 {@code SET key value EX ttl}, 소진은 {@code GETDEL key} 한 번이라 같은 nonce 는 한 요청만 꺼낼 수 있다.
 */
@Component
@RequiredArgsConstructor
public class IntegrityNonceStore {

	private static final String KEY_PREFIX = "auth:integrity:nonce:";

	private final StringRedisTemplate redis;

	public void save(String nonce, String deviceIdHash, Duration ttl) {
		redis.opsForValue().set(key(nonce), deviceIdHash, ttl);
	}

	/** nonce 를 꺼내면서 지운다(원자적, 한 번만 성공). 없거나 만료됐으면 empty */
	public Optional<String> consume(String nonce) {
		return Optional.ofNullable(redis.opsForValue().getAndDelete(key(nonce)));
	}

	private static String key(String nonce) {
		return KEY_PREFIX + nonce;
	}
}
