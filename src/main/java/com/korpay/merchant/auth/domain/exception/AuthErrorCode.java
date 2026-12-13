package com.korpay.merchant.auth.domain.exception;

import com.korpay.merchant.support.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 인증 맥락 오류(로그인·2단계·생체·본인 확인·비밀번호). status 는 앱 공통 행동(400 화면 오류 / 401 로그인 흐름)만 나누고 화면은 code 로 분기한다. */
@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {

	// 로그인 / 계정 상태
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "아이디 또는 비밀번호가 올바르지 않습니다."),
	ACCOUNT_LOCKED(HttpStatus.BAD_REQUEST, "ACCOUNT_LOCKED", "인증 오류가 누적되어 계정이 잠겼습니다. 관리자에게 문의해 주세요."),
	ACCOUNT_SUSPENDED(HttpStatus.BAD_REQUEST, "ACCOUNT_SUSPENDED", "정지된 사용자입니다. 고객센터로 문의해 주세요."),
	LOGIN_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "LOGIN_NOT_ALLOWED", "로그인 권한이 없습니다."),
	UNSUPPORTED_LOGIN_TYPE(HttpStatus.BAD_REQUEST, "UNSUPPORTED_LOGIN_TYPE", "지원하지 않는 인증 유형입니다."),

	// 기기 무결성 (auth.integrity.mode = ENFORCE 일 때만)
	DEVICE_INSECURE(HttpStatus.BAD_REQUEST, "DEVICE_INSECURE", "보안 위험이 있는 기기에서는 이용할 수 없습니다."),
	/** iOS: 앱의 App Attest 키가 서버에 등록되지 않음 → 앱은 POST /api/auth/integrity/attest 로 등록한 뒤 다시 로그인 */
	DEVICE_ATTESTATION_REQUIRED(HttpStatus.BAD_REQUEST, "DEVICE_ATTESTATION_REQUIRED", "기기 확인이 필요합니다. 다시 시도해 주세요."),

	// 로그인 세션 (Redis, 사용자당 최신 Access-Token 1개만 유효)
	SESSION_EXPIRED(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "세션이 만료되었습니다. 다시 로그인해 주세요."),
	SESSION_REPLACED(HttpStatus.UNAUTHORIZED, "SESSION_REPLACED", "다른 기기에서 로그인되어 로그아웃되었습니다."),

	// 챌린지
	CHALLENGE_EXPIRED(HttpStatus.UNAUTHORIZED, "CHALLENGE_EXPIRED", "인증 시간이 만료되었습니다. 처음부터 다시 로그인해 주세요."),

	// OTP
	OTP_INVALID(HttpStatus.UNAUTHORIZED, "OTP_INVALID", "인증번호가 올바르지 않습니다."),
	OTP_EXPIRED(HttpStatus.UNAUTHORIZED, "OTP_EXPIRED", "인증번호가 만료되었습니다. 다시 요청해 주세요."),
	OTP_CHANNEL_INVALID(HttpStatus.BAD_REQUEST, "OTP_CHANNEL_INVALID", "허용되지 않는 인증 수단입니다."),
	OTP_CHANNEL_NOT_SENDABLE(HttpStatus.BAD_REQUEST, "OTP_CHANNEL_INVALID", "TOTP는 발송이 필요 없습니다."),
	OTP_SEND_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "OTP_SEND_LIMIT_EXCEEDED", "발송 횟수를 초과했습니다. 처음부터 다시 로그인해 주세요."),
	TOTP_NOT_ENROLLED(HttpStatus.BAD_REQUEST, "TOTP_NOT_ENROLLED", "TOTP가 등록되지 않았습니다."),

	// 생체(기기 키 서명) 인증
	/** 로그인 2단계 생체 인증 실패. 생체 챌린지·기기 비밀키·미등록·서명·클레임 불일치를 구분하지 않는다. 서명·클레임 불일치만 로그인 잠금 횟수에 합산한다. 앱은 같은 challengeToken 으로 OTP 를 쓸 수 있다 */
	BIOMETRIC_INVALID(HttpStatus.UNAUTHORIZED, "BIOMETRIC_INVALID", "생체 인증에 실패했습니다. 인증번호로 인증해 주세요."),
	/** 생체 키 등록 실패(공개키 형식·곡선 불량 또는 등록 서명 불일치) */
	BIOMETRIC_KEY_INVALID(HttpStatus.BAD_REQUEST, "BIOMETRIC_KEY_INVALID", "생체 인증 키를 등록할 수 없습니다."),
	/** 생체 키 등록 챌린지가 없음·만료·재사용·다른 기기/세션 것 (로그인 상태는 유지되므로 401 이 아니다) */
	BIOMETRIC_CHALLENGE_INVALID(HttpStatus.BAD_REQUEST, "BIOMETRIC_CHALLENGE_INVALID", "생체 인증 요청이 만료되었습니다. 다시 시도해 주세요."),

	// 본인 확인(step-up, 로그인 상태에서 민감 작업 전 OTP 재확인). 로그인 상태는 유지되므로 모두 400 이다(401 은 앱이 로그인 흐름으로 보낸다)
	/** 로그인 직후(recent-auth)가 아니고 본인 확인도 하지 않음 → 앱은 step-up(시작 → 발송 → 확인) 뒤 다시 요청한다 */
	STEP_UP_REQUIRED(HttpStatus.BAD_REQUEST, "STEP_UP_REQUIRED", "본인 확인이 필요합니다."),
	/** 본인 확인을 시작하지 않았거나 시간이 지남 → 시작부터 다시 */
	STEP_UP_EXPIRED(HttpStatus.BAD_REQUEST, "STEP_UP_EXPIRED", "본인 확인 시간이 만료되었습니다. 다시 시도해 주세요."),
	/** 이 로그인(세션)에서 본인 확인 인증번호 발송 횟수 초과 */
	STEP_UP_SEND_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "STEP_UP_SEND_LIMIT_EXCEEDED", "발송 횟수를 초과했습니다. 다시 로그인한 뒤 시도해 주세요."),
	/** 인증번호 불일치(로그인과 같은 실패 횟수에 합산, data.remainingAttempts) */
	STEP_UP_OTP_INVALID(HttpStatus.BAD_REQUEST, "STEP_UP_OTP_INVALID", "인증번호가 올바르지 않습니다."),
	/** 인증번호 없음·만료·이미 사용 → 다시 발송 */
	STEP_UP_OTP_EXPIRED(HttpStatus.BAD_REQUEST, "STEP_UP_OTP_EXPIRED", "인증번호가 만료되었습니다. 다시 요청해 주세요."),

	// 비밀번호
	CURRENT_PASSWORD_INVALID(HttpStatus.BAD_REQUEST, "CURRENT_PASSWORD_INVALID", "현재 비밀번호가 올바르지 않습니다."),
	PASSWORD_POLICY_VIOLATION(HttpStatus.BAD_REQUEST, "PASSWORD_POLICY_VIOLATION", "비밀번호 규칙에 맞지 않습니다."),
	PASSWORD_REUSED(HttpStatus.BAD_REQUEST, "PASSWORD_REUSED", "최근에 사용한 비밀번호는 사용할 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
