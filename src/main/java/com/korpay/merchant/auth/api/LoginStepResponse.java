package com.korpay.merchant.auth.api;

import com.korpay.merchant.auth.api.dto.AuthSessionResponse;
import com.korpay.merchant.auth.api.dto.AuthStepResponse;
import com.korpay.merchant.auth.api.dto.MfaChallengeResponse;
import com.korpay.merchant.auth.api.dto.PasswordChangeRequiredResponse;
import com.korpay.merchant.auth.application.LoginStep;
import com.korpay.merchant.support.security.AuthAuditContext;
import lombok.experimental.UtilityClass;

/** 로그인 단계 결과를 200 응답으로 옮긴다. 완료면 세션, 아니면 다음 단계(MFA·비밀번호 변경) 안내다. */
@UtilityClass
class LoginStepResponse {

	/** ex) {@code MfaRequired} → {@code {step: MFA_REQUIRED, challengeToken: ...}} */
	static AuthStepResponse from(LoginStep step) {
		return switch (step) {
			case LoginStep.Completed completed -> AuthSessionResponse.from(completed.getSession(), completed.getAccessToken());
			case LoginStep.MfaRequired mfa -> nextStep(MfaChallengeResponse.from(mfa.getChallenge()));
			case LoginStep.PasswordChangeRequired passwordChange ->
					nextStep(PasswordChangeRequiredResponse.from(passwordChange.getChallenge()));
		};
	}

	private static AuthStepResponse nextStep(AuthStepResponse response) {
		AuthAuditContext.result(response.getStep()); // 200 이지만 로그인 미완료 단계임을 감사 로그에 구분해 남긴다
		return response;
	}
}
