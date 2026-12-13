package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.BiometricEnrollCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/** 생체 키 등록 요청(Bearer 필요). 등록 챌린지 클레임을 새 키로 서명한 JWS 를 보낸다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class BiometricEnrollRequest {

	@NotBlank
	@Size(max = 64)
	private final String challengeId;

	/** EC P-256 공개키 X.509 SPKI base64url (P-256 은 91바이트 → 122자) */
	@NotBlank
	@Size(max = 200)
	private final String publicKey;

	/** 등록 챌린지 클레임 + iat 를 이 키로 서명한 JWS compact(ES256) — 키 보유 증명 */
	@NotBlank
	@Size(max = 2048)
	private final String jws;

	/** 로그인 완료 때 받은 기기 비밀키 */
	@NotBlank
	@Size(max = 128)
	private final String deviceSecret;

	@NotBlank
	@Pattern(regexp = "(?i)IOS|ANDROID", message = "IOS 또는 ANDROID 만 허용합니다")
	private final String platform;

	public BiometricEnrollCommand toCommand() {
		String upperPlatform = platform.toUpperCase(Locale.ROOT);
		return BiometricEnrollCommand.with()
				.challengeId(challengeId)
				.publicKey(publicKey)
				.jws(jws)
				.deviceSecret(deviceSecret)
				.platform(upperPlatform)
				.create();
	}
}
