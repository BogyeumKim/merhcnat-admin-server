package com.app.demo.auth.application;

import com.app.demo.auth.domain.BiometricChallenge;
import com.app.demo.auth.domain.BiometricChallengeStore;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** 테스트용 챌린지 저장소: Redis GETDEL 처럼 한 번 꺼내면 지운다 */
class InMemoryBiometricChallengeStore implements BiometricChallengeStore {

	private final Map<String, BiometricChallenge> challenges = new HashMap<>();

	@Override
	public void save(BiometricChallenge challenge, Duration ttl) {
		challenges.put(challenge.challengeId(), challenge);
	}

	@Override
	public Optional<BiometricChallenge> consume(String challengeId) {
		return Optional.ofNullable(challenges.remove(challengeId));
	}
}
