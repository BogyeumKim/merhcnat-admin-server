package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.IntegrityCheck;
import com.korpay.merchant.auth.domain.model.IntegrityErrorPolicy;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.auth.infrastructure.integrity.DeviceIntegrityVerifier;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IntegrityEnforceGuardTest {

	@Test
	@DisplayName("ENFORCE 인데 플랫폼 설정이 하나라도 없으면 기동을 막는다(어느 플랫폼인지 알려준다)")
	void enforceNeedsAllPlatforms() {
		assertThatThrownBy(() -> new IntegrityEnforceGuard(props(IntegrityMode.ENFORCE), List.of(verifier("ANDROID", true), verifier("IOS", false))))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("IOS");
		assertThatCode(() -> new IntegrityEnforceGuard(props(IntegrityMode.ENFORCE), List.of(verifier("ANDROID", true), verifier("IOS", true))))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AUDIT·OFF 는 설정이 없어도 기동한다(로컬·개발 서버)")
	void auditStartsWithoutConfig() {
		assertThatCode(() -> new IntegrityEnforceGuard(props(IntegrityMode.AUDIT), List.of(verifier("IOS", false)))).doesNotThrowAnyException();
		assertThatCode(() -> new IntegrityEnforceGuard(props(IntegrityMode.OFF), List.of(verifier("IOS", false)))).doesNotThrowAnyException();
	}

	private static IntegrityProperties props(IntegrityMode mode) {
		return new IntegrityProperties(mode, 300, IntegrityErrorPolicy.ALLOW);
	}

	private static DeviceIntegrityVerifier verifier(String platform, boolean configured) {
		return new DeviceIntegrityVerifier() {
			@Override
			public String platform() {
				return platform;
			}

			@Override
			public boolean isConfigured() {
				return configured;
			}

			@Override
			public IntegrityCheck verify(DeviceInfo device, IntegrityProof proof) {
				return IntegrityCheck.passed();
			}
		};
	}
}
