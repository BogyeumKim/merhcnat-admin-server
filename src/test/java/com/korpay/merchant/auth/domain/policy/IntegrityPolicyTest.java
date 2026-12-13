package com.korpay.merchant.auth.domain.policy;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.IntegrityErrorPolicy;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.support.exception.CommonErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class IntegrityPolicyTest {

	@Test
	@DisplayName("ENFORCE: PASSED 만 통과, FAILED·MISSING·UNVERIFIED 는 DEVICE_INSECURE, 미등록 키는 DEVICE_ATTESTATION_REQUIRED")
	void enforceAllowsOnlyPassed() {
		IntegrityErrorPolicy allow = IntegrityErrorPolicy.ALLOW;
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED, allow)).isEmpty();
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.FAILED, allow)).contains(AuthErrorCode.DEVICE_INSECURE);
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.MISSING, allow)).contains(AuthErrorCode.DEVICE_INSECURE);
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.UNVERIFIED, allow)).contains(AuthErrorCode.DEVICE_INSECURE);
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.ATTESTATION_REQUIRED, allow))
				.contains(AuthErrorCode.DEVICE_ATTESTATION_REQUIRED);
	}

	@Test
	@DisplayName("ENFORCE 의 검증 서버 장애(ERROR): ALLOW 면 통과, BLOCK 이면 503 INTEGRITY_CHECK_UNAVAILABLE")
	void verifierErrorFollowsPolicy() {
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.ERROR, IntegrityErrorPolicy.ALLOW)).isEmpty();
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.ERROR, IntegrityErrorPolicy.BLOCK))
				.contains(CommonErrorCode.INTEGRITY_CHECK_UNAVAILABLE);
	}

	@ParameterizedTest
	@EnumSource(IntegrityVerdict.class)
	@DisplayName("AUDIT·OFF 는 어떤 판정도 막지 않는다")
	void auditAndOffNeverBlock(IntegrityVerdict verdict) {
		assertThat(IntegrityPolicy.check(IntegrityMode.AUDIT, verdict, IntegrityErrorPolicy.BLOCK)).isEmpty();
		assertThat(IntegrityPolicy.check(IntegrityMode.OFF, verdict, IntegrityErrorPolicy.BLOCK)).isEmpty();
	}
}
