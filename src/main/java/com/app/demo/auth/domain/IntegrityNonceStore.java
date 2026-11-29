package com.app.demo.auth.domain;

import java.time.Duration;
import java.util.Optional;

/** 무결성 검증용 일회용 nonce 저장소 포트 (구현: Redis). 값은 발급받은 기기 ID 의 SHA-256 해시다. */
public interface IntegrityNonceStore {

	void save(String nonce, String deviceIdHash, Duration ttl);

	/** nonce 를 꺼내면서 지운다(원자적, 한 번만 성공). 없거나 만료됐으면 empty */
	Optional<String> consume(String nonce);
}
