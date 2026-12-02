package com.app.demo.auth.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 앱에 내려줄 생체 챌린지. 앱은 payload 를 기기 키로 서명해 challengeId 와 함께 보낸다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricChallengeResult {

	private final String challengeId;

	private final String payload;

	private final long expiresInSeconds;
}
