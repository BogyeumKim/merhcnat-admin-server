package com.korpay.merchant.auth.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 무결성 판정과 내부 사유(감사 로그 integrityReason 용, 응답에는 넣지 않는다). ex) (FAILED, "DEVICE_NOT_TRUSTED") */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class IntegrityCheck {

	private final IntegrityVerdict verdict;

	private final @Nullable String reason;

	public static IntegrityCheck passed() {
		return new IntegrityCheck(IntegrityVerdict.PASSED, null);
	}

	public static IntegrityCheck of(IntegrityVerdict verdict, String reason) {
		return new IntegrityCheck(verdict, reason);
	}

	public static IntegrityCheck failed(String reason) {
		return new IntegrityCheck(IntegrityVerdict.FAILED, reason);
	}
}
