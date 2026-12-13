package com.korpay.merchant.auth.api.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 본인 확인 성공(200 {verified:true, expiresInSeconds}). 이 시간 안에 생체 등록 챌린지를 요청한다(한 번만 쓸 수 있다) */
@JsonPropertyOrder({"verified", "expiresInSeconds"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StepUpVerifiedResponse {

	private final boolean verified;

	private final long expiresInSeconds;

	public static StepUpVerifiedResponse verified(long expiresInSeconds) {
		return StepUpVerifiedResponse.with().verified(true).expiresInSeconds(expiresInSeconds).create();
	}
}
