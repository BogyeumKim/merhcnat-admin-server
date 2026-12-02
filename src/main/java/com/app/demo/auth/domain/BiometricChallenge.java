package com.app.demo.auth.domain;

import org.jspecify.annotations.Nullable;

/**
 * 생체 서명용 일회용 챌린지. 서버(Redis)에만 저장하고, 앱은 이 값으로 만든 클레임({@link BiometricSigningClaims})을
 * JWS(ES256)로 서명해 보낸다. 검증할 때도 앱이 보낸 값이 아니라 저장한 챌린지로 기대 클레임을 다시 만들어 비교한다.
 *
 * @param challengeId   챌린지 ID(난수, Redis 키)
 * @param purpose       용도(ENROLL / LOGIN)
 * @param deviceIdHash  발급받은 기기 ID 의 SHA-256 hex
 * @param userId        ENROLL 이면 발급받은 사용자, LOGIN 이면 null
 * @param sessionJti    ENROLL 이면 발급 때의 Access-Token jti(세션이 바뀌면 쓸 수 없음), LOGIN 이면 null
 * @param issuedAt      발급 시각(epoch 초)
 */
public record BiometricChallenge(
		String challengeId,
		BiometricPurpose purpose,
		String deviceIdHash,
		@Nullable String userId,
		@Nullable String sessionJti,
		long issuedAt) {
}
