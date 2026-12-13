package com.korpay.merchant.auth.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;

import com.korpay.merchant.auth.infrastructure.redis.BiometricChallengeStore;
import com.korpay.merchant.auth.domain.model.BiometricChallenge;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/** 테스트용 챌린지 저장소 mock: Redis GETDEL 처럼 한 번 꺼내면 지운다 */
@UtilityClass
class InMemoryBiometricChallengeStore {

	static BiometricChallengeStore create() {
		Map<String, BiometricChallenge> challenges = new HashMap<>();
		BiometricChallengeStore store = mock(BiometricChallengeStore.class);
		willAnswer(call -> challenges.put(call.<BiometricChallenge>getArgument(0).getChallengeId(), call.getArgument(0)))
				.given(store).save(any(), any());
		given(store.consume(anyString())).willAnswer(call -> Optional.ofNullable(challenges.remove(call.<String>getArgument(0))));
		return store;
	}
}
