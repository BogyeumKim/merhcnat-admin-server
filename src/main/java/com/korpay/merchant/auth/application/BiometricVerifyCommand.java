package com.korpay.merchant.auth.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 생체 2단계 인증 요청. 기기는 challengeToken 에 실린 기기(로그인 1단계의 기기)를 쓴다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricVerifyCommand {

	/** 로그인 1단계(MFA_REQUIRED)에서 받은 챌린지 토큰 */
	private final String challengeToken;

	/** 같은 응답의 biometric.challengeId */
	private final String challengeId;

	/** biometric.claims + iat 를 등록 키로 서명한 JWS compact(ES256) */
	private final String jws;

	/** 이 기기의 기기 비밀키 */
	private final String deviceSecret;
}
