package com.app.demo.auth.domain;

import org.jspecify.annotations.Nullable;

/**
 * 생체 서명용 일회용 챌린지. 서버(Redis)에만 저장하고, 앱은 {@link #payload()} 문자열을 기기 키로 서명해 보낸다.
 * 검증할 때도 앱이 보낸 문자열이 아니라 저장한 값으로 payload 를 다시 만들어 서명을 확인한다.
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

	/** payload 형식 버전. 형식을 바꾸면 올린다 */
	private static final String VERSION = "BIO1";

	/** 이 앱의 서명임을 나타내는 고정 값(다른 서비스의 서명 요청과 섞이지 않게) */
	private static final String APP_ID = "app.demo.merchant";

	/** 앱이 서명할 문자열. ex) {@code BIO1|LOGIN|<challengeId>|<deviceIdHash>|1764633600|app.demo.merchant} */
	public String payload() {
		return String.join("|", VERSION, purpose.name(), challengeId, deviceIdHash, Long.toString(issuedAt), APP_ID);
	}
}
