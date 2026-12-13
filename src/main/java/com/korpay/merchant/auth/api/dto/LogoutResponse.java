package com.korpay.merchant.auth.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 로그아웃 성공(200) 본문. 지울 세션이 없어도 같은 응답이다(멱등). ex) {@code {"loggedOut": true}} */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LogoutResponse {

	/** 로그아웃 완료 여부(성공 응답이므로 항상 true) */
	private final boolean loggedOut;

	public static LogoutResponse success() {
		return LogoutResponse.with().loggedOut(true).create();
	}
}
