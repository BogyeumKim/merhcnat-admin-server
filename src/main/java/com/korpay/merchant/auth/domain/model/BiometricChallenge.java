package com.korpay.merchant.auth.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * 생체 서명용 일회용 챌린지(Redis 에만 저장, JSON). 앱은 여기서 만든 클레임({@link BiometricSigningClaims})을 서명하고,
 * 서버는 앱이 보낸 값이 아니라 저장한 챌린지로 기대 클레임을 다시 만들어 비교한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricChallenge {

	/** 챌린지 ID(난수, Redis 키) */
	private final String challengeId;

	/** 용도(ENROLL / LOGIN) */
	private final BiometricPurpose purpose;

	/** 발급받은 기기 ID 의 SHA-256 hex */
	private final String deviceIdHash;

	/** 발급받은 사용자 */
	private final String userId;

	/** ENROLL 이면 발급 때의 Access-Token jti(세션이 바뀌면 쓸 수 없음), LOGIN 이면 로그인 시도의 MFA 챌린지 jti */
	private final String sessionJti;

	/** 발급 시각(epoch 초) */
	private final long issuedAt;

	/**
	 * ENROLL: 발급 때 등록돼 있던 키 ID(없으면 null). 등록은 이 값이 그대로일 때만 저장한다
	 * (그 사이 해제된 키를 늦은 등록이 되살리지 않게). LOGIN 은 null
	 */
	private final @Nullable String enrolledKeyId;
}
