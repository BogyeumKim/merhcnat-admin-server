package com.korpay.merchant.auth.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class IntegrityPolicyTest {

	@Test
	@DisplayName("ENFORCE 에서 FAILED·MISSING 만 DEVICE_INSECURE, 그 외 모드·판정은 통과")
	void blocksOnlyInsecureVerdictsWhenEnforced() {
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.FAILED)).contains(AuthErrorCode.DEVICE_INSECURE);
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.MISSING)).contains(AuthErrorCode.DEVICE_INSECURE);
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.UNVERIFIED)).isEmpty();
		assertThat(IntegrityPolicy.check(IntegrityMode.ENFORCE, IntegrityVerdict.PASSED)).isEmpty();
		assertThat(IntegrityPolicy.check(IntegrityMode.AUDIT, IntegrityVerdict.FAILED)).isEmpty();
	}
}
