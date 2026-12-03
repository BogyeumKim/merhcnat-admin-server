package com.app.demo.auth.api.dto;

import com.app.demo.auth.application.SessionResult;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 로그인 완료(200, step=SUCCESS). 본문 최상위에 그대로 내려간다. deviceState: NONE | MATCH | CHANGED.
 * 만료된 비밀번호는 로그인 완료 전에 변경을 강제하므로 passwordChangeRequired 는 호환용이며 보통 false 다.
 */
@JsonPropertyOrder({"step", "userId", "accessToken", "loginType", "userType", "deviceState", "passwordChangeRequired", "passwordChangeSkippable", "passwordChangedAt", "deviceSecret", "biometricEnrolled", "biometricKeyId"})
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

	/** Access-Token(JWT). 이후 요청의 {@code Authorization: Bearer <accessToken>} 으로 쓴다(헤더가 아니라 본문으로 내려준다). 앱은 SecureStore 에 보관한다 */
	private final String accessToken;

	private final @Nullable Integer loginType;

	private final @Nullable Integer userType;

	private final String deviceState;

	private final boolean passwordChangeRequired;

	private final boolean passwordChangeSkippable;

	private final @Nullable LocalDateTime passwordChangedAt;

	/**
	 * OTP·비밀번호 변경을 거쳐 기기를 등록했을 때만 한 번 내려가는 기기 비밀키. 앱은 SecureStore 에 보관하고
	 * 다음 로그인의 device.deviceSecret 으로 보낸다. 그 외에는 응답에서 제외
	 */
	private final @Nullable String deviceSecret;

	/** 이 기기에 생체 로그인 키가 등록돼 있는지. false 인데 앱에 로컬 키가 있으면 앱은 로컬 키를 지운다 */
	private final boolean biometricEnrolled;

	/**
	 * 등록된 생체 키 ID 앞 8자(SPKI DER SHA-256 소문자 hex 의 앞 8글자). 미등록이면 응답에서 제외.
	 * 앱은 로컬 키로 계산한 값과 비교해 다르면(다른 키가 등록됨) 생체 로그인을 쓰지 않고 재등록을 안내한다
	 */
	private final @Nullable String biometricKeyId;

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
				.create();
	}
}
