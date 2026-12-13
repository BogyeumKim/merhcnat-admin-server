package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.PasswordChangeResult;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 로그인 상태 비밀번호 변경 성공(200) 본문.
 * 세션이 새 토큰으로 교체되므로 앱은 이후 요청에 이 accessToken 을 쓴다(이전 토큰은 즉시 SESSION_REPLACED).
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PasswordChangedResponse {

	/** 새 Access-Token(JWT) */
	private final String accessToken;

	/** 분석 사용자 ID(사용자마다 고정된 무작위 UUID v4). 로그인 완료 응답의 analyticsId 와 같은 값 */
	private final String analyticsId;

	public static PasswordChangedResponse from(PasswordChangeResult result) {
		return PasswordChangedResponse.with()
				.accessToken(result.getAccessToken().getValue())
				.analyticsId(result.getAnalyticsId())
				.create();
	}
}
