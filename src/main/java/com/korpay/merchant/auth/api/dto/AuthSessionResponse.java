package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.SessionResult;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 로그인 완료(200, step=SUCCESS). 본문 최상위에 그대로 내려간다. deviceState: NONE | MATCH | CHANGED.
 * passwordChangeRequired 는 호환용(만료 비밀번호는 완료 전에 변경을 강제하므로 보통 false).
 */
@JsonPropertyOrder({"step", "userId", "accessToken", "loginType", "userType", "deviceState", "passwordChangeRequired", "passwordChangeSkippable", "passwordChangedAt", "deviceSecret", "biometricEnrolled", "biometricKeyId", "analyticsId"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuthSessionResponse implements AuthStepResponse {

	/** 로그인 완료. accessToken 을 이후 요청의 Bearer 토큰으로 쓴다 */
	@Override
	public String getStep() {
		return "SUCCESS";
	}

	private final String userId;

	/** Access-Token(JWT, 본문으로 내려줌). 이후 요청의 {@code Authorization: Bearer} 값. 앱은 SecureStore 에 보관 */
	private final String accessToken;

	private final @Nullable Integer loginType;

	private final @Nullable Integer userType;

	private final String deviceState;

	private final boolean passwordChangeRequired;

	private final boolean passwordChangeSkippable;

	private final @Nullable LocalDateTime passwordChangedAt;

	/**
	 * 기기 비밀키. 로그인 완료(OTP·생체·비밀번호 변경)마다 새로 발급하므로 앱은 매번 SecureStore 에 저장하고
	 * 다음 로그인의 device.deviceSecret 으로 보낸다. 발급하지 않은 응답에서는 제외
	 */
	private final @Nullable String deviceSecret;

	/** 이 기기에 생체 로그인 키가 등록돼 있는지. false 인데 앱에 로컬 키가 있으면 앱은 로컬 키를 지운다 */
	private final boolean biometricEnrolled;

	/**
	 * 등록된 생체 키 ID 앞 8자(SPKI DER SHA-256 소문자 hex 의 앞 8글자). 미등록이면 응답에서 제외.
	 * 앱은 로컬 키로 계산한 값과 비교해 다르면(다른 키가 등록됨) 생체 로그인을 쓰지 않고 재등록을 안내한다
	 */
	private final @Nullable String biometricKeyId;

	/** 분석 사용자 ID(사용자마다 고정된 무작위 UUID v4, 소문자·하이픈). 앱은 Firebase Analytics setUserId 에 쓴다(로그인 아이디 대신) */
	private final String analyticsId;

	public static AuthSessionResponse from(SessionResult s, String accessToken) {
		String deviceState = s.getDeviceState().name();
		return AuthSessionResponse.with()
				.userId(s.getUserId())
				.accessToken(accessToken)
				.loginType(s.getLoginType())
				.userType(s.getUserType())
				.deviceState(deviceState)
				.passwordChangeRequired(s.isPasswordChangeRequired())
				.passwordChangeSkippable(false)
				.passwordChangedAt(s.getPasswordChangedAt())
				.deviceSecret(s.getDeviceSecret())
				.biometricEnrolled(s.isBiometricEnrolled())
				.biometricKeyId(s.getBiometricKeyId())
				.analyticsId(s.getAnalyticsId())
				.create();
	}
}
