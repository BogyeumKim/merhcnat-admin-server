package com.korpay.merchant.auth.application;

import com.korpay.merchant.user.domain.model.DeviceState;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 로그인된 세션 정보. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class SessionResult {

	private final String userId;

	private final @Nullable Integer loginType;

	private final @Nullable Integer userType;

	private final DeviceState deviceState;

	private final boolean passwordChangeRequired;

	private final @Nullable LocalDateTime passwordChangedAt;

	/** 이 기기에 생체 로그인 키가 등록돼 있는지(로그인 완료 시점). 앱은 로컬 키 보유 여부와 맞춘다 */
	private final boolean biometricEnrolled;

	/** 등록된 생체 키 ID 앞 8자(BiometricKey.shortId). 미등록이면 null */
	private final @Nullable String biometricKeyId;

	/** 분석(Firebase Analytics) 사용자 ID: 사용자마다 고정된 무작위 UUID v4 */
	private final String analyticsId;

	/** 이번 로그인으로 새로 발급한 기기 비밀키(원문). 로그인 완료마다 회전하며 앱이 SecureStore 에 보관한다 */
	private final @Nullable String deviceSecret;
}
