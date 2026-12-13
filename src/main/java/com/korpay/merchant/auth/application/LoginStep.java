package com.korpay.merchant.auth.application;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 로그인 단계 결과. 각 단계가 성공하면 HTTP 200 으로 내려가고, 응답의 step 으로 다음 단계를 구분한다.
 * <ul>
 *   <li>{@link Completed}: 로그인 완료(SUCCESS, accessToken 은 응답 본문)</li>
 *   <li>{@link MfaRequired}: id/pw 통과, 2단계 인증(OTP 또는 생체) 필요(MFA_REQUIRED)</li>
 *   <li>{@link PasswordChangeRequired}: 임시비밀번호 또는 만료된 비밀번호라 새 비밀번호 등록 필요(PASSWORD_CHANGE_REQUIRED)</li>
 * </ul>
 */
public sealed interface LoginStep {

	@Getter
	@AllArgsConstructor
	final class Completed implements LoginStep {
		private final SessionResult session;
		private final String accessToken;
	}

	@Getter
	@AllArgsConstructor
	final class MfaRequired implements LoginStep {
		private final MfaChallenge challenge;
	}

	@Getter
	@AllArgsConstructor
	final class PasswordChangeRequired implements LoginStep {
		private final PasswordChangeChallenge challenge;
	}
}
