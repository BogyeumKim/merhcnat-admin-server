package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.BiometricSigningClaims;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 앱에 내려줄 생체 챌린지. 앱은 claims 에 iat 를 더해 기기 키로 JWS(ES256) 서명하고 challengeId 와 함께 보낸다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricChallengeResult {

	private final String challengeId;

	/** 앱이 그대로 서명할 클레임 */
	private final BiometricSigningClaims claims;

	private final long expiresInSeconds;

	/** LOGIN: 서버에 등록된 생체 키 ID 앞 8자(BiometricKey.shortId). 앱은 서명 전에 자기 키와 비교해 다르면 서명하지 않고 OTP 로 간다. ENROLL 은 null */
	private final @Nullable String keyId;
}
