package com.app.demo.auth.application;

import com.app.demo.auth.config.BiometricProperties;
import com.app.demo.auth.domain.BiometricChallenge;
import com.app.demo.auth.domain.BiometricChallengeStore;
import com.app.demo.auth.domain.BiometricPurpose;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** 생체 서명용 일회용 챌린지 발급·소진(Redis). 등록·로그인이 함께 쓴다. */
@Component
@RequiredArgsConstructor
class BiometricChallengeService {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int CHALLENGE_ID_BYTES = 32;

	private final BiometricChallengeStore store;
	private final BiometricProperties props;
	private final Clock clock;

	/** 새 챌린지를 저장하고 앱에 내려줄 값(ID·서명할 문자열·유효시간)을 돌려준다 */
	BiometricChallengeResult issue(BiometricPurpose purpose, String deviceIdHash, @Nullable String userId, @Nullable String sessionJti) {
		long ttlSeconds = props.challengeTtlSeconds();
		BiometricChallenge challenge = new BiometricChallenge(newChallengeId(), purpose, deviceIdHash, userId, sessionJti,
				clock.instant().getEpochSecond());
		store.save(challenge, Duration.ofSeconds(ttlSeconds));
		return BiometricChallengeResult.with()
				.challengeId(challenge.challengeId())
				.payload(challenge.payload())
				.expiresInSeconds(ttlSeconds)
				.create();
	}

	/** 꺼내면서 지운다(한 번만 성공). 없음·만료·이미 사용이면 empty */
	Optional<BiometricChallenge> consume(String challengeId) {
		return store.consume(challengeId);
	}

	/** 256bit 난수 → base64url(패딩 없음) */
	private static String newChallengeId() {
		byte[] bytes = new byte[CHALLENGE_ID_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
