package com.app.demo.auth.application;

import com.app.demo.auth.infrastructure.biometric.BiometricProperties;

import com.app.demo.auth.infrastructure.redis.BiometricChallengeStore;
import com.app.demo.auth.domain.model.BiometricChallenge;
import com.app.demo.auth.domain.model.BiometricKey;
import com.app.demo.auth.domain.model.BiometricPurpose;
import com.app.demo.auth.domain.model.BiometricSigningClaims;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** 생체 서명용 일회용 챌린지 발급·소진(Redis). 등록(세션 jti)·로그인 2단계(MFA jti)가 함께 쓴다. */
@Component
@RequiredArgsConstructor
class BiometricChallengeService {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int CHALLENGE_ID_BYTES = 32;

	private final BiometricChallengeStore store;
	private final BiometricProperties props;
	private final Clock clock;

	/**
	 * 새 챌린지를 저장하고 앱에 내려줄 값(ID·서명할 클레임·유효시간)을 돌려준다.
	 *
	 * @param enrolledKeyId 지금 등록된 생체 키 ID(없으면 null). ENROLL 은 챌린지에 담아 등록 저장 조건으로 쓰고,
	 *                      LOGIN 은 앞 8자를 응답 keyId 로 내려 앱이 자기 키와 비교하게 한다
	 */
	BiometricChallengeResult issue(BiometricPurpose purpose, String deviceIdHash, String userId, String sessionJti,
			@Nullable String enrolledKeyId) {
		long ttlSeconds = props.getChallengeTtlSeconds();
		BiometricChallenge challenge = BiometricChallenge.with()
				.challengeId(newChallengeId())
				.purpose(purpose)
				.deviceIdHash(deviceIdHash)
				.userId(userId)
				.sessionJti(sessionJti)
				.issuedAt(clock.instant().getEpochSecond())
				.enrolledKeyId(enrolledKeyId)
				.create();
		store.save(challenge, Duration.ofSeconds(ttlSeconds));
		String keyId = purpose == BiometricPurpose.LOGIN && enrolledKeyId != null ? BiometricKey.shortId(enrolledKeyId) : null;
		return BiometricChallengeResult.with()
				.challengeId(challenge.getChallengeId())
				.claims(claimsOf(challenge))
				.expiresInSeconds(ttlSeconds)
				.keyId(keyId)
				.create();
	}

	/** 꺼내면서 지운다(한 번만 성공). 없음·만료·이미 사용이면 empty */
	Optional<BiometricChallenge> consume(String challengeId) {
		return store.consume(challengeId);
	}

	/** 이 챌린지로 앱이 서명해야 하는 클레임(발급 응답과 검증 기대값이 같은 곳에서 만들어진다) */
	BiometricSigningClaims claimsOf(BiometricChallenge challenge) {
		return BiometricSigningClaims.with()
				.nonce(challenge.getChallengeId())
				.aud(props.getAudience())
				.azp(props.getAuthorizedParty())
				.purpose(challenge.getPurpose().name())
				.dih(challenge.getDeviceIdHash())
				.create();
	}

	/** 256bit 난수 → base64url(패딩 없음) */
	private static String newChallengeId() {
		byte[] bytes = new byte[CHALLENGE_ID_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
