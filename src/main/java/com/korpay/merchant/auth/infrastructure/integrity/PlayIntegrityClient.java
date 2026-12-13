package com.korpay.merchant.auth.infrastructure.integrity;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google Play Integrity API {@code decodeIntegrityToken} 호출(Google 서버가 토큰을 복호화·검증해 판정을 돌려준다).
 * 인증은 Application Default Credentials(환경 변수 GOOGLE_APPLICATION_CREDENTIALS = 서비스 계정 키 파일 경로, GCP 위에서는 연결된 서비스 계정).
 * 자격 증명은 첫 호출 때 읽는다(설정 없는 로컬에서도 기동되게).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlayIntegrityClient {

	private static final String SCOPE = "https://www.googleapis.com/auth/playintegrity";

	private final PlayIntegrityProperties props;
	private final JsonMapper jsonMapper;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private volatile @Nullable GoogleCredentials credentials;

	/**
	 * 토큰을 복호화한 tokenPayloadExternal 을 돌려준다. Google 이 토큰을 거절하면(400: 형식 오류·다른 앱 토큰) empty.
	 * @throws PlayIntegrityUnavailableException 장애·할당량 초과(429)·인증 오류(401/403)·타임아웃 — 기기 판정과 무관한 실패
	 */
	public Optional<JsonNode> decode(String packageName, String integrityToken) {
		HttpResponse<String> response = send(packageName, integrityToken);
		int status = response.statusCode();
		if (status == 400) {
			return Optional.empty();
		}
		if (status != 200) {
			throw new PlayIntegrityUnavailableException("HTTP_" + status);
		}
		try {
			return Optional.of(jsonMapper.readTree(response.body()).path("tokenPayloadExternal"));
		} catch (JacksonException e) {
			throw new PlayIntegrityUnavailableException("BAD_RESPONSE");
		}
	}

	private HttpResponse<String> send(String packageName, String integrityToken) {
		String body = jsonMapper.writeValueAsString(Map.of("integrity_token", integrityToken));
		String url = "https://playintegrity.googleapis.com/v1/%s:decodeIntegrityToken".formatted(URLEncoder.encode(packageName, StandardCharsets.UTF_8));
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(url))
					.timeout(Duration.ofSeconds(props.getRequestTimeoutSeconds()))
					.header("Authorization", "Bearer " + accessToken())
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body))
					.build();
			return http.send(request, HttpResponse.BodyHandlers.ofString());
		} catch (IOException e) {
			throw new PlayIntegrityUnavailableException(e.getClass().getSimpleName());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new PlayIntegrityUnavailableException("INTERRUPTED");
		}
	}

	private String accessToken() throws IOException {
		GoogleCredentials current = credentials;
		if (current == null) {
			current = GoogleCredentials.getApplicationDefault().createScoped(List.of(SCOPE));
			credentials = current;
		}
		current.refreshIfExpired();
		AccessToken token = current.getAccessToken();
		if (token == null) {
			throw new IOException("access token 없음");
		}
		return token.getTokenValue();
	}

	/** 검증 서버를 쓸 수 없음(기기 판정 아님). 메시지는 사유 코드만(토큰·응답 원문 금지) */
	public static class PlayIntegrityUnavailableException extends RuntimeException {

		public PlayIntegrityUnavailableException(String reason) {
			super(reason);
		}

		/** 사유 코드. ex) HTTP_503, HttpTimeoutException */
		public String reason() {
			return String.valueOf(getMessage());
		}
	}
}
