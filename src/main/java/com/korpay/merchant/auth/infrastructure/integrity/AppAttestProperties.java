package com.korpay.merchant.auth.infrastructure.integrity;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** iOS App Attest 검증 설정 (prefix: auth.integrity.ios). 비밀 값은 없다(검증은 Apple 루트 인증서로 서버 안에서 한다). */
@Validated
@ConfigurationProperties(prefix = "auth.integrity.ios")
@Getter
@AllArgsConstructor
public class AppAttestProperties {

	/** Apple Developer Team ID(10자). 비어 있으면 iOS 검증을 하지 않는다(UNVERIFIED) */
	private final @Nullable String teamId;

	/** 앱 bundle ID */
	private final @Nullable String bundleId;

	/** App Attest 환경: 스토어·TestFlight 빌드 PRODUCTION, Xcode 개발 빌드 DEVELOPMENT(앱 entitlement 와 같아야 한다) */
	@NotNull
	private final AppAttestEnvironment environment;

	public boolean isConfigured() {
		return teamId != null && !teamId.isBlank() && bundleId != null && !bundleId.isBlank();
	}

	/** rpIdHash 기준 App ID = TeamID.bundleId. ex) ("ABCDE12345", "com.example.app") → "ABCDE12345.com.example.app" */
	public String appId() {
		return teamId + "." + bundleId;
	}

	public enum AppAttestEnvironment {
		PRODUCTION,
		DEVELOPMENT
	}
}
