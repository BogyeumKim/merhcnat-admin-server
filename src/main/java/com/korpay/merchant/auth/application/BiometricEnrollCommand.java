package com.korpay.merchant.auth.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 생체 키 등록 요청. 등록 챌린지 클레임을 새 키로 서명한 JWS 로 키를 가지고 있음을 증명한다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricEnrollCommand {

	private final String challengeId;

	/** EC P-256 공개키 X.509 SPKI base64url */
	private final String publicKey;

	/** 등록 챌린지 클레임을 이 키(publicKey)로 서명한 JWS compact(ES256) — 키 보유 증명 */
	private final String jws;

	/** 등록 기기 비밀키 원문(로그인 완료 때 받은 값) */
	private final String deviceSecret;

	/** IOS | ANDROID (대문자로 정규화된 값) */
	private final String platform;
}
