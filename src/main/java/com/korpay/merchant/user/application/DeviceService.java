package com.korpay.merchant.user.application;

import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.user.domain.exception.UserErrorCode;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.policy.DevicePolicy;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 등록 기기의 푸시 설정(POST /api/devices/me). */
@Service
@RequiredArgsConstructor
public class DeviceService {

	private final UserInfoRepository infos;
	private final Clock clock;

	/**
	 * 보낸 필드만 반영: 알림 끔(pushEnabled=false) → 토큰 삭제, 푸시 토큰 → 저장, 둘 다 없음 → 변경 없음.
	 * 토큰의 기기가 등록 기기이고 기기 비밀키도 맞아야 한다.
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
		String registeredDeviceId = Objects.requireNonNull(info.getDeviceId()); // 없으면 위에서 DEVICE_NOT_FOUND

		// ── [2단계] 푸시 토큰: 알림 끔 → 삭제 / 보낸 값 없음 → 변경 없음 / 형식 → 저장 ──
		LocalDateTime now = LocalDateTime.now(clock);
		if (cmd.isPushDisabled()) {
			if (!infos.clearPush(user.getUserId(), registeredDeviceId, now)) {
				throw new BusinessException(UserErrorCode.DEVICE_NOT_FOUND);
			}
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
}
