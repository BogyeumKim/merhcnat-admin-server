package com.korpay.merchant.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** 인증 관련 컨트롤러 경로가 바뀌어도 감사 로그 이벤트가 조용히 빠지지 않도록, 실제 매핑과 이벤트 표를 대조한다. */
@SpringBootTest
@ActiveProfiles("local")
class AuthAuditEventCoverageTest {

	/** 로그인 단계 밖이지만 감사 대상인 계정 관리 경로 */
	private static final Set<String> ACCOUNT_PATHS = Set.of("/api/users/me/password", "/api/devices/me",
			"/api/users/me/biometric", "/api/users/me/biometric/challenge",
			"/api/users/me/step-up", "/api/users/me/step-up/otp/send", "/api/users/me/step-up/otp/verify");

	@Autowired
	@Qualifier("requestMappingHandlerMapping") // 앱 컨트롤러 매핑(actuator 매핑 제외)
	RequestMappingHandlerMapping handlerMapping;

	@Test
	@DisplayName("모든 /api/auth/** 와 계정 관리 핸들러에 감사 이벤트가 있다")
	void everyAuthHandlerHasEvent() {
		List<String> missing = new ArrayList<>();
		handlerMapping.getHandlerMethods().keySet().forEach(info -> {
			for (String path : info.getPatternValues()) {
				if (!path.startsWith("/api/auth/") && !ACCOUNT_PATHS.contains(path)) {
					continue;
				}
				for (RequestMethod method : info.getMethodsCondition().getMethods()) {
					if (AuthAuditFilter.eventFor(method.name(), path) == null) {
						missing.add(method + " " + path);
					}
				}
			}
		});

		assertThat(missing).isEmpty();
	}
}
