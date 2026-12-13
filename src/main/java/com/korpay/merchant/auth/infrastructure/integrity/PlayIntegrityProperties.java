package com.korpay.merchant.auth.infrastructure.integrity;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Android Play Integrity 검증 설정 (prefix: auth.integrity.android). 비밀 값은 없다.
 * Google 호출 인증은 서비스 계정 키 파일을 가리키는 표준 환경 변수 GOOGLE_APPLICATION_CREDENTIALS(Application Default Credentials)로만 받는다.
 */
@Validated
@ConfigurationProperties(prefix = "auth.integrity.android")
@Getter
@AllArgsConstructor
public class PlayIntegrityProperties {

	private static final int SHA256_BYTES = 32;

	/** 앱 패키지 이름(applicationId). 비어 있으면 Android 검증을 하지 않는다(UNVERIFIED) */
	private final @Nullable String packageName;

	/** Play 앱 서명 키 인증서 SHA-256(Play Console → 테스트 및 출시 → 앱 무결성 → 앱 서명). 콜론 hex 또는 base64(url) 둘 다 받는다 */
	@NotNull
	private final List<String> certificateSha256Digests;

	/** 토큰 발급 시각(requestDetails.timestampMillis)이 서버 시각과 이만큼 이내여야 한다 */
	@Positive
	private final long tokenMaxAgeSeconds;

	/** Google decodeIntegrityToken 호출 응답 제한 시간 */
	@Positive
	private final long requestTimeoutSeconds;

	public boolean isConfigured() {
		return packageName != null && !packageName.isBlank() && !certificateSha256Digests.isEmpty();
	}

	/** 인증서 지문이 하나라도 SHA-256(32바이트)으로 읽히지 않으면 기동을 막는다 */
	@AssertTrue(message = "auth.integrity.android.certificate-sha256-digests 에 SHA-256 지문(콜론 hex 또는 base64)이 아닌 값이 있습니다")
	public boolean isValidDigests() {
		return certificateSha256Digests.stream().allMatch(digest -> digestBytes(digest).isPresent());
	}

	/** Google 응답 표기(base64url, 패딩 없음)로 바꾼 허용 지문 */
	public Set<String> allowedDigests() {
		return certificateSha256Digests.stream()
				.flatMap(digest -> digestBytes(digest).stream())
				.map(bytes -> Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
				.collect(Collectors.toUnmodifiableSet());
	}

	/** ex) "AB:CD:…"(32바이트 hex) 또는 base64/base64url → 32바이트. 그 외 empty */
	static Optional<byte[]> digestBytes(String digest) {
		String value = digest.strip();
		String hex = value.replace(":", "").toLowerCase(Locale.ROOT);
		if (hex.matches("[0-9a-f]{64}")) {
			return Optional.of(HexFormat.of().parseHex(hex));
		}
		try {
			byte[] bytes = Base64.getDecoder().decode(value.replace('-', '+').replace('_', '/'));
			return bytes.length == SHA256_BYTES ? Optional.of(bytes) : Optional.empty();
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}
}
