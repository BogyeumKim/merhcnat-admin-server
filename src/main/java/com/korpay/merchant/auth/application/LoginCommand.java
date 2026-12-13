package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.IntegrityProof;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 1단계 로그인 요청. device 는 생성 시점에 이미 검증된 값 객체다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LoginCommand {

	private final String userId;

	private final String password;

	private final DeviceInfo device;

	/** 등록 기기임을 증명하는 비밀키(이전 로그인 완료 때 발급). 생체 2단계 인증 제공 여부에만 쓴다 */
	private final @Nullable String deviceSecret;

	/** 기기 무결성 증명. 보내지 않았으면 null */
	private final @Nullable IntegrityProof integrity;
}
