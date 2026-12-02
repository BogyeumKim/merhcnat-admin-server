package com.app.demo.auth.domain;

import java.time.Duration;
import java.util.Optional;

/** 생체 서명 챌린지 저장소 포트 (구현: Redis). 한 번 꺼내면 지워진다. */
public interface BiometricChallengeStore {

	void save(BiometricChallenge challenge, Duration ttl);

	/** 챌린지를 꺼내면서 지운다(원자적, 한 번만 성공). 없거나 만료됐으면 empty */
	Optional<BiometricChallenge> consume(String challengeId);
}
