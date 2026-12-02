package com.app.demo.auth.application;

import com.app.demo.auth.domain.IntegrityProof;
import com.app.demo.user.domain.DeviceInfo;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 생체 로그인 요청. device 는 생성 시점에 이미 검증된 값 객체다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BiometricLoginCommand {

	private final String challengeId;

	/** 로그인 챌린지 클레임을 등록 키로 서명한 JWS compact(ES256) */
	private final String jws;

	private final DeviceInfo device;

	/** 등록 기기 비밀키. 없으면 실패(401 BIOMETRIC_INVALID) */
	private final @Nullable String deviceSecret;

	/** 기기 무결성 증명. 보내지 않았으면 null */
	private final @Nullable IntegrityProof integrity;
}
