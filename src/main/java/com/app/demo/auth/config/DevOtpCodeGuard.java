package com.app.demo.auth.config;

import java.util.Arrays;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 개발용 고정 OTP(otp.dev-fixed-code)는 활성 프로필이 정확히 local 하나일 때만 허용하고, 그 밖에서는 서버 기동을 막는다.
 * 고정 OTP 가 운영에 남으면 누구나 2단계 인증을 통과하므로, 설정 실수를 기동 시점에 바로 드러낸다.
 * (기본 프로필이 없어 프로필을 빠뜨리면 local 이 켜지지 않고, local 에 prod 등을 함께 켜도 거부된다.)
 */
@Component
class DevOtpCodeGuard {

	private static final String LOCAL = "local";

	DevOtpCodeGuard(OtpProperties otpProps, Environment environment) {
		String fixed = otpProps.getDevFixedCode();
		boolean enabled = fixed != null && !fixed.isBlank();
		boolean localOnly = Arrays.equals(environment.getActiveProfiles(), new String[] {LOCAL});
		if (enabled && !localOnly) {
			throw new IllegalStateException("otp.dev-fixed-code 는 local 프로필 단독 실행에서만 사용할 수 있습니다. 운영 설정에서 제거하세요.");
		}
	}
}
