package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import java.security.SecureRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 발송할 OTP 숫자열 생성(로그인 2단계·본인 확인 공통). [개발용] 고정 OTP 가 설정되어 있으면 그 값을 쓴다(local 단독, DevOtpCodeGuard). */
@Component
@RequiredArgsConstructor
class OtpCodeGenerator {

	private static final SecureRandom RANDOM = new SecureRandom();

	private final OtpProperties otpProps;

	/** 암호학적으로 안전한 난수로 otp.length 자리 숫자열 */
	String generate() {
		String fixed = otpProps.getDevFixedCode();
		if (otpProps.hasDevFixedCode() && fixed != null) {
			return fixed;
		}
		StringBuilder sb = new StringBuilder(otpProps.getLength());
		for (int i = 0; i < otpProps.getLength(); i++) {
			sb.append(RANDOM.nextInt(10));
		}
		return sb.toString();
	}
}
