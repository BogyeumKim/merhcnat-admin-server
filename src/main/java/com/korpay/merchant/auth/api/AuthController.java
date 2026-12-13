package com.korpay.merchant.auth.api;

import com.korpay.merchant.auth.api.dto.AuthStepResponse;
import com.korpay.merchant.auth.api.dto.LoginRequest;
import com.korpay.merchant.auth.api.dto.OtpSendRequest;
import com.korpay.merchant.auth.api.dto.OtpSentResponse;
import com.korpay.merchant.auth.api.dto.OtpVerifyRequest;
import com.korpay.merchant.auth.api.dto.TempPasswordChangeRequest;
import com.korpay.merchant.auth.application.LoginCommand;
import com.korpay.merchant.auth.application.LoginService;
import com.korpay.merchant.auth.application.LoginStep;
import com.korpay.merchant.auth.application.OtpSendCommand;
import com.korpay.merchant.auth.application.OtpSendService;
import com.korpay.merchant.auth.application.OtpSentResult;
import com.korpay.merchant.auth.application.OtpVerifyCommand;
import com.korpay.merchant.auth.application.OtpVerifyService;
import com.korpay.merchant.auth.application.TempPasswordChangeCommand;
import com.korpay.merchant.auth.application.TempPasswordService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 로그인(2단계 인증) API. 각 단계가 성공하면 HTTP 200 이고 step 으로 다음 단계를 구분한다. 실패는 4xx/5xx + {@code ErrorResponse} 다.
 * <ul>
 *   <li>SUCCESS                  : 로그인 완료. accessToken 을 이후 요청의 Bearer 토큰으로 쓴다</li>
 *   <li>MFA_REQUIRED             : id/pw 통과, 2단계 인증 필요. challengeToken 으로 OTP(otp/send·otp/verify) 또는 생체(biometric/verify)</li>
 *   <li>PASSWORD_CHANGE_REQUIRED : 임시비밀번호 또는 만료된 비밀번호(reason). challengeToken 으로 {@code /password/temp} 호출</li>
 * </ul>
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class AuthController {

	private final LoginService loginService;
	private final OtpSendService otpSendService;
	private final OtpVerifyService otpVerifyService;
	private final TempPasswordService tempPasswordService;

	/** 1단계: id/pw + 기기정보 검증 */
	@PostMapping(value = "/api/auth/login", consumes = MediaType.APPLICATION_JSON_VALUE)
	public AuthStepResponse login(@Valid @RequestBody LoginRequest request) {
		log.info("Login received");

		LoginCommand command = request.toCommand();
		LoginStep step = loginService.login(command);

		return LoginStepResponse.from(step);
	}

	/** 카카오/SMS/이메일 OTP 발송 */
	@PostMapping(value = "/api/auth/otp/send", consumes = MediaType.APPLICATION_JSON_VALUE)
	public OtpSentResponse sendOtp(@Valid @RequestBody OtpSendRequest request) {
		log.info("OTP send received");

		OtpSendCommand command = request.toCommand();
		OtpSentResult result = otpSendService.sendOtp(command);

		return OtpSentResponse.from(result);
	}

	/** OTP 검증. 통과하면 로그인 완료(기기 등록·교체), 임시·만료 비밀번호면 PASSWORD_CHANGE_REQUIRED */
	@PostMapping(value = "/api/auth/otp/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
	public AuthStepResponse verifyOtp(@Valid @RequestBody OtpVerifyRequest request) {
		log.info("OTP verify received");

		OtpVerifyCommand command = request.toCommand();
		LoginStep step = otpVerifyService.verifyOtp(command);

		return LoginStepResponse.from(step);
	}

	/**
	 * 비밀번호 변경 단계(임시·만료 비밀번호, challengeToken 필요, Bearer 불필요). 성공하면 로그인 완료.
	 * 400 CURRENT_PASSWORD_INVALID(5회 합산 잠금) / PASSWORD_POLICY_VIOLATION / PASSWORD_REUSED / ACCOUNT_LOCKED, 401 CHALLENGE_EXPIRED
	 */
	@PostMapping(value = "/api/auth/password/temp", consumes = MediaType.APPLICATION_JSON_VALUE)
	public AuthStepResponse changeTempPassword(@Valid @RequestBody TempPasswordChangeRequest request) {
		log.info("Temp password change received");

		TempPasswordChangeCommand command = request.toCommand();
		LoginStep step = tempPasswordService.changeTempPassword(command);

		return LoginStepResponse.from(step);
	}
}
