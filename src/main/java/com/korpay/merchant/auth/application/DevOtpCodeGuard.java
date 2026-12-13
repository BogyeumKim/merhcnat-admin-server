package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import java.util.Arrays;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 개발용 고정 OTP(otp.dev-fixed-code)는 활성 프로필이 local 하나일 때만 허용하고, 아니면 기동을 막는다.
 * 운영에 남으면 누구나 2단계 인증을 통과하기 때문이다(local + prod 처럼 함께 켜도 거부).
 */
@Component
class DevOtpCodeGuard {

	private static final String LOCAL = "local";

	DevOtpCodeGuard(OtpProperties otpProps, Environment environment) {
		boolean enabled = otpProps.hasDevFixedCode();
		boolean localOnly = Arrays.equals(environment.getActiveProfiles(), new String[] {LOCAL});
		if (enabled && !localOnly) {
			throw new IllegalStateException("otp.dev-fixed-code 는 local 프로필 단독 실행에서만 사용할 수 있습니다. 운영 설정에서 제거하세요.");
		}
	}
}
