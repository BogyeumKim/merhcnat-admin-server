package com.korpay.merchant.auth.api;

import com.korpay.merchant.auth.api.dto.AuthStepResponse;
import com.korpay.merchant.auth.api.dto.BiometricChallengeResponse;
import com.korpay.merchant.auth.api.dto.BiometricEnrollRequest;
import com.korpay.merchant.auth.api.dto.BiometricEnrolledResponse;
import com.korpay.merchant.auth.api.dto.BiometricVerifyRequest;
import com.korpay.merchant.auth.application.BiometricChallengeResult;
import com.korpay.merchant.auth.application.BiometricEnrollCommand;
import com.korpay.merchant.auth.application.BiometricEnrollService;
import com.korpay.merchant.auth.application.BiometricVerifyCommand;
import com.korpay.merchant.auth.application.BiometricVerifyService;
import com.korpay.merchant.auth.application.LoginStep;
import com.korpay.merchant.support.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 생체(기기 키 서명) 인증 API. 지문·얼굴은 기기 밖으로 나오지 않고, 앱은 서버가 준 챌린지 클레임을 생체 확인 뒤에만 쓸 수 있는 기기 키로 서명(JWS ES256)한다.
 * <ul>
 *   <li>등록·해제({@code /api/users/me/biometric*}): Bearer 필요</li>
 *   <li>로그인 2단계({@code /api/auth/biometric/verify}): 비밀번호 통과 뒤 OTP 대신. 성공 응답은 otp/verify 와 같은 step 응답</li>
 * </ul>
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class BiometricController {

	private final BiometricEnrollService enrollService;
	private final BiometricVerifyService verifyService;

	/** 등록 챌린지 발급(본문 없음). 이 세션·이 기기에서만 쓸 수 있다 */
	@PostMapping("/api/users/me/biometric/challenge")
	public BiometricChallengeResponse issueEnrollChallenge(@AuthenticationPrincipal AuthUser user) {
		log.info("Biometric enroll challenge received");

		BiometricChallengeResult challenge = enrollService.issueEnrollChallenge(user);

		return BiometricChallengeResponse.from(challenge);
	}

	/** 생체 키 등록(재등록은 덮어씀). 400 BIOMETRIC_CHALLENGE_INVALID / BIOMETRIC_KEY_INVALID / DEVICE_NOT_FOUND / DEVICE_NOT_VERIFIED / UNSUPPORTED_LOGIN_TYPE */
	@PostMapping(value = "/api/users/me/biometric", consumes = MediaType.APPLICATION_JSON_VALUE)
	public BiometricEnrolledResponse enroll(
			@AuthenticationPrincipal AuthUser user,
			@Valid @RequestBody BiometricEnrollRequest request) {

		log.info("Biometric enroll received");

		BiometricEnrollCommand command = request.toCommand();
		String keyId = enrollService.enroll(user, command);

		return BiometricEnrolledResponse.enrolled(keyId);
	}

	/** 생체 키 해제(본문 없음, 멱등) */
	@DeleteMapping("/api/users/me/biometric")
	public BiometricEnrolledResponse delete(@AuthenticationPrincipal AuthUser user) {
		log.info("Biometric delete received");

		enrollService.delete(user);

		return BiometricEnrolledResponse.deleted();
	}

	/**
	 * 로그인 2단계 생체 인증(OTP 대신). 1단계 MFA_REQUIRED 응답의 challengeToken·biometric 으로 요청한다.
	 * 200 SUCCESS / PASSWORD_CHANGE_REQUIRED, 401 CHALLENGE_EXPIRED(챌린지 토큰) · 401 BIOMETRIC_INVALID(사유 구분 없음, 같은 challengeToken 으로 OTP 가능) · 400 ACCOUNT_LOCKED 등
	 */
	@PostMapping(value = "/api/auth/biometric/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
	public AuthStepResponse verify(@Valid @RequestBody BiometricVerifyRequest request) {
		log.info("Biometric verify received");

		BiometricVerifyCommand command = request.toCommand();
		LoginStep step = verifyService.verify(command);

		return LoginStepResponse.from(step);
	}
}
