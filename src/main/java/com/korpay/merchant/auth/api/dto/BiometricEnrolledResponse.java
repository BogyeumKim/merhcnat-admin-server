package com.korpay.merchant.auth.api.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 생체 키 등록(200 {enrolled:true, keyId}) / 해제(200 {enrolled:false}) 본문 */
@JsonPropertyOrder({"enrolled", "keyId"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricEnrolledResponse {

	private final boolean enrolled;

	/** 등록한 키 ID(공개키 SHA-256 hex). 해제 응답에서는 제외 */
	private final @Nullable String keyId;

	public static BiometricEnrolledResponse enrolled(String keyId) {
		return BiometricEnrolledResponse.with().enrolled(true).keyId(keyId).create();
	}

	public static BiometricEnrolledResponse deleted() {
		return BiometricEnrolledResponse.with().enrolled(false).create();
	}
}
