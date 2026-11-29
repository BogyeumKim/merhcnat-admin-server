package com.app.demo.user.application;

import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.exception.ErrorCode;
import com.app.demo.global.security.AuthUser;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.domain.policy.DevicePolicy;
import com.app.demo.user.exception.UserErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 등록 기기의 푸시 토큰 관리 유스케이스. */
@Service
@RequiredArgsConstructor
public class DeviceService {

	private final UserInfoRepository infos;
	private final Clock clock;

	/**
	 * 현재 등록 기기의 푸시 설정을 갱신한다. 보낸 필드만 반영: 알림 끔(pushEnabled=false) → 토큰 삭제, 푸시 토큰 → 저장, 둘 다 없음 → 변경 없음.
	 * Access-Token 이 이 등록 기기에서 발급된 것이고(기기 ID 해시 일치), 기기 비밀키도 맞아야 한다.
	 * 기기 ID 는 비밀이 아니므로 ID 만으로는 다른 사람의 푸시 토큰을 덮어쓸 수 없게 한다.
	 */
	public void updatePush(AuthUser user, DeviceUpdateCommand cmd) {
		// ── [1단계] 기기: 토큰에 기기 있음 → 등록 기기 일치(400 DEVICE_NOT_FOUND) → 기기 비밀키(400 DEVICE_NOT_VERIFIED) ──
		String tokenDeviceIdHash = user.getDeviceIdHash();
		if (tokenDeviceIdHash == null) {
			throw new BusinessException(UserErrorCode.DEVICE_NOT_IN_TOKEN);
		}
		UserInfo info = infos.find(user.getUserId()).orElseThrow(() -> new BusinessException(UserErrorCode.DEVICE_NOT_FOUND));
		Optional<ErrorCode> deviceRejection = DevicePolicy.checkRegisteredDevice(tokenDeviceIdHash, info, cmd.getDeviceSecret());
		if (deviceRejection.isPresent()) {
			throw new BusinessException(deviceRejection.orElseThrow());
		}
		// 등록 기기가 없으면 checkRegisteredDevice 가 DEVICE_NOT_FOUND 로 거절했다.
		String registeredDeviceId = Objects.requireNonNull(info.getDeviceId());

		// ── [2단계] 푸시 토큰: 알림 끔 → 삭제 / 보낸 값 없음 → 변경 없음 / 형식 → 저장 ──
		LocalDateTime now = LocalDateTime.now(clock);
		if (cmd.isPushDisabled()) {
			clearPush(user.getUserId(), registeredDeviceId, now);
			return;
		}
		String expoPushToken = cmd.getExpoPushToken();
		if (expoPushToken == null || expoPushToken.isBlank()) {
			return; // 갱신할 값 없음
		}
		String token = expoPushToken.trim();
		Optional<ErrorCode> tokenRejection = DevicePolicy.checkPushToken(token);
		if (tokenRejection.isPresent()) {
			throw new BusinessException(tokenRejection.orElseThrow());
		}
		if (!infos.updatePush(user.getUserId(), registeredDeviceId, token, now)) {
			throw new BusinessException(UserErrorCode.DEVICE_NOT_FOUND);
		}
	}

	/** 기기 알림이 꺼졌으면 이 기기로 푸시를 보내지 않도록 토큰을 지운다(이미 비어 있어도 성공) */
	private void clearPush(String userId, String registeredDeviceId, LocalDateTime now) {
		if (!infos.clearPush(userId, registeredDeviceId, now)) {
			throw new BusinessException(UserErrorCode.DEVICE_NOT_FOUND);
		}
	}
}
