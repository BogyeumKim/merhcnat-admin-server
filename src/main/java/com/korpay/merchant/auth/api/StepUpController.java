package com.korpay.merchant.auth.api;

import com.korpay.merchant.auth.api.dto.StepUpOtpSendRequest;
import com.korpay.merchant.auth.api.dto.StepUpOtpSentResponse;
import com.korpay.merchant.auth.api.dto.StepUpOtpVerifyRequest;
import com.korpay.merchant.auth.api.dto.StepUpStartResponse;
import com.korpay.merchant.auth.api.dto.StepUpVerifiedResponse;
import com.korpay.merchant.auth.application.StepUpSendCommand;
import com.korpay.merchant.auth.application.StepUpSentResult;
import com.korpay.merchant.auth.application.StepUpService;
import com.korpay.merchant.auth.application.StepUpStartResult;
import com.korpay.merchant.auth.application.StepUpVerifyCommand;
import com.korpay.merchant.support.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 본인 확인(step-up) API (Bearer 필요). 로그인 상태에서 민감 작업(생체 키 등록) 전에 인증번호로 한 번 더 확인한다.
 * 시작 → 발송 → 확인 순서이고 오류는 모두 400(로그인 상태 유지)이다.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class StepUpController {

	private final StepUpService stepUpService;

	/** 본인 확인 시작(본문 없음). 400 UNSUPPORTED_LOGIN_TYPE */
	@PostMapping("/api/users/me/step-up")
	public StepUpStartResponse start(@AuthenticationPrincipal AuthUser user) {
		log.info("Step-up start received");

		StepUpStartResult result = stepUpService.start(user);

		return StepUpStartResponse.from(result);
	}

	/** 인증번호 발송. 400 STEP_UP_EXPIRED / OTP_CHANNEL_INVALID / STEP_UP_SEND_LIMIT_EXCEEDED */
	@PostMapping(value = "/api/users/me/step-up/otp/send", consumes = MediaType.APPLICATION_JSON_VALUE)
	public StepUpOtpSentResponse send(
			@AuthenticationPrincipal AuthUser user,
			@Valid @RequestBody StepUpOtpSendRequest request) {

		log.info("Step-up OTP send received");

		StepUpSendCommand command = request.toCommand();
		StepUpSentResult result = stepUpService.send(user, command);

		return StepUpOtpSentResponse.from(result);
	}

	/** 인증번호 확인. 400 STEP_UP_EXPIRED / STEP_UP_OTP_EXPIRED / STEP_UP_OTP_INVALID(data.remainingAttempts) / ACCOUNT_LOCKED */
	@PostMapping(value = "/api/users/me/step-up/otp/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
	public StepUpVerifiedResponse verify(
			@AuthenticationPrincipal AuthUser user,
			@Valid @RequestBody StepUpOtpVerifyRequest request) {

		log.info("Step-up OTP verify received");

		StepUpVerifyCommand command = request.toCommand();
		long expiresInSeconds = stepUpService.verify(user, command);

		return StepUpVerifiedResponse.verified(expiresInSeconds);
	}
}
