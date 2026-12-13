package com.korpay.merchant.auth.domain.policy;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.IntegrityErrorPolicy;
import com.korpay.merchant.auth.domain.model.IntegrityMode;
import com.korpay.merchant.auth.domain.model.IntegrityVerdict;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.ErrorCode;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * 무결성 검증 결과로 로그인을 막을지 가른다. ENFORCE 에서만 막는다.
 * UNVERIFIED(설정 없음)도 막는다 — ENFORCE 는 설정이 없으면 기동하지 않으므로 여기까지 왔다면 설정 오류이고, 안전한 쪽(차단)을 고른다.
 */
@UtilityClass
public class IntegrityPolicy {

	/** ex) (ENFORCE, FAILED, _) → DEVICE_INSECURE, (AUDIT, FAILED, _) → empty, (ENFORCE, ERROR, ALLOW) → empty */
	public Optional<ErrorCode> check(IntegrityMode mode, IntegrityVerdict verdict, IntegrityErrorPolicy onVerifierError) {
		if (mode != IntegrityMode.ENFORCE) {
			return Optional.empty();
		}
		return switch (verdict) {
			case PASSED -> Optional.empty();
			case ATTESTATION_REQUIRED -> Optional.of(AuthErrorCode.DEVICE_ATTESTATION_REQUIRED);
			case ERROR -> onVerifierError == IntegrityErrorPolicy.BLOCK
					? Optional.of(CommonErrorCode.INTEGRITY_CHECK_UNAVAILABLE)
					: Optional.empty();
			case FAILED, MISSING, UNVERIFIED -> Optional.of(AuthErrorCode.DEVICE_INSECURE);
		};
	}
}
