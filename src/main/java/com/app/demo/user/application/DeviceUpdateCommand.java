package com.app.demo.user.application;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 푸시 설정 갱신 요청. 보낸 필드만 반영한다(알림 끔 → 토큰 삭제, 토큰 → 저장, 둘 다 없음 → 변경 없음). */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DeviceUpdateCommand {

	/** 로그인 완료 때 받은 기기 비밀키 */
	private final String deviceSecret;

	/** 새 푸시 토큰. 없으면 갱신하지 않는다 */
	private final @Nullable String expoPushToken;

	/** 기기 알림 권한. false 면 푸시 토큰을 지운다 */
	private final @Nullable Boolean pushEnabled;

	/** 기기 알림이 꺼져 푸시 토큰을 지워야 하는가 */
	public boolean isPushDisabled() {
		return Boolean.FALSE.equals(pushEnabled);
	}
}
