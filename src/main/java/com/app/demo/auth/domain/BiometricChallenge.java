package com.app.demo.auth.domain;

import org.jspecify.annotations.Nullable;

/**
 * 생체 서명용 일회용 챌린지. 서버(Redis)에만 저장하고, 앱은 이 값으로 만든 클레임({@link BiometricSigningClaims})을
 * JWS(ES256)로 서명해 보낸다. 검증할 때도 앱이 보낸 값이 아니라 저장한 챌린지로 기대 클레임을 다시 만들어 비교한다.
 *
 * @param challengeId   챌린지 ID(난수, Redis 키)
 * @param purpose       용도(ENROLL / LOGIN)
 * @param deviceIdHash  발급받은 기기 ID 의 SHA-256 hex
 * @param userId        발급받은 사용자
 * @param sessionJti    ENROLL 이면 발급 때의 Access-Token jti(세션이 바뀌면 쓸 수 없음), LOGIN 이면 로그인 시도의 MFA 챌린지 jti
 * @param issuedAt      발급 시각(epoch 초)
 * @param enrolledKeyId ENROLL 이면 발급 때 등록돼 있던 생체 키 ID(없었으면 null). 등록 저장은 이 값이 그대로일 때만 한다
 *                      (그 사이 해제·재등록이 있었으면 늦게 온 등록이 되살리지 않게). LOGIN 은 항상 null.
 *                      이 필드가 없던 배포 전 챌린지(최대 TTL 동안)는 null 로 읽혀, 키가 있는 사용자의 등록은 거절된다(다시 요청)
 */
public record BiometricChallenge(
		String challengeId,
		BiometricPurpose purpose,
		String deviceIdHash,
		String userId,
		String sessionJti,
		long issuedAt,
		@Nullable String enrolledKeyId) {
}
