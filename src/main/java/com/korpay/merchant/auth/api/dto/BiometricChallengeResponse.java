package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.BiometricChallengeResult;
import com.korpay.merchant.auth.domain.model.BiometricSigningClaims;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 생체 챌린지 발급 성공(200) 본문. 앱은 claims 에 iat(필수, 초)를 더해 기기 키로 JWS(ES256) 서명하고,
 * expiresInSeconds 안에 challengeId 와 함께 보낸다(일회용).
 */
@JsonPropertyOrder({"challengeId", "expiresInSeconds", "keyId", "claims"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricChallengeResponse {

	private final String challengeId;

	private final long expiresInSeconds;

	/**
	 * 로그인 2단계(MFA_REQUIRED.biometric)에만: 서버에 등록된 생체 키 ID 앞 8자(SPKI DER SHA-256 소문자 hex 의 앞 8글자).
	 * 앱은 서명 전에 자기 키와 비교하고, 다르면 서명하지 않고 OTP 로 진행한다. 등록 챌린지 응답에는 없다
	 */
	private final @Nullable String keyId;

	/** JWS 클레임에 그대로 넣을 값(앱은 해석·변경하지 않는다) */
	private final Claims claims;

	public static BiometricChallengeResponse from(BiometricChallengeResult r) {
		return BiometricChallengeResponse.with()
				.challengeId(r.getChallengeId())
				.expiresInSeconds(r.getExpiresInSeconds())
				.keyId(r.getKeyId())
				.claims(Claims.from(r.getClaims()))
				.create();
	}

	@JsonPropertyOrder({"nonce", "aud", "azp", "purpose", "dih"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Claims {

		/** 서버 챌린지 값(일회용) */
		private final String nonce;

		/** 이 서버 */
		private final String aud;

		/** 이 앱 */
		private final String azp;

		/** ENROLL | LOGIN */
		private final String purpose;

		/** 기기 ID 의 SHA-256 hex */
		private final String dih;

		static Claims from(BiometricSigningClaims c) {
			return Claims.with()
					.nonce(c.getNonce())
					.aud(c.getAud())
					.azp(c.getAzp())
					.purpose(c.getPurpose())
					.dih(c.getDih())
					.create();
		}
	}
}
