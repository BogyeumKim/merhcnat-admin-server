package com.app.demo.auth.api.dto;

import com.app.demo.auth.application.BiometricChallengeResult;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 생체 챌린지 발급 성공(200) 본문. 앱은 payload 를 기기 키로 서명해 expiresInSeconds 안에 challengeId 와 함께 보낸다(일회용). */
@JsonPropertyOrder({"challengeId", "payload", "expiresInSeconds"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricChallengeResponse {

	private final String challengeId;

	/** 서명할 문자열(UTF-8 그대로 서명). 형식은 서버가 정하며 앱은 해석하지 않는다 */
	private final String payload;

	private final long expiresInSeconds;

	public static BiometricChallengeResponse from(BiometricChallengeResult r) {
		return BiometricChallengeResponse.with()
				.challengeId(r.getChallengeId())
				.payload(r.getPayload())
				.expiresInSeconds(r.getExpiresInSeconds())
				.create();
	}
}
