package com.app.demo.auth.domain.policy;

import com.app.demo.auth.domain.IntegrityMode;
import com.app.demo.auth.domain.IntegrityVerdict;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.ErrorCode;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/** 무결성 검증 결과로 로그인을 막을지 가른다. ENFORCE 에서만 막고, 실제 검증기가 없을 때(UNVERIFIED)는 통과시킨다. */
@UtilityClass
public class IntegrityPolicy {

	/** ex) (ENFORCE, FAILED) → {@code DEVICE_INSECURE}, (AUDIT, FAILED) → empty, (ENFORCE, UNVERIFIED) → empty */
	public Optional<ErrorCode> check(IntegrityMode mode, IntegrityVerdict verdict) {
		boolean insecure = verdict == IntegrityVerdict.FAILED || verdict == IntegrityVerdict.MISSING;
		if (mode == IntegrityMode.ENFORCE && insecure) {
			return Optional.of(AuthErrorCode.DEVICE_INSECURE);
		}
		return Optional.empty();
	}
}
