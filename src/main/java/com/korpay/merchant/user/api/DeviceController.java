package com.korpay.merchant.user.api;

import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.user.api.dto.DeviceUpdateRequest;
import com.korpay.merchant.user.api.dto.DeviceUpdatedResponse;
import com.korpay.merchant.user.application.DeviceService;
import com.korpay.merchant.user.application.DeviceUpdateCommand;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 기기 API(Bearer 필요) */
@RestController
@RequiredArgsConstructor
@Slf4j
public class DeviceController {

	private final DeviceService deviceService;

	/** 현재 등록 기기의 푸시 설정 갱신. 200 {@code {updated: true}} */
	@PostMapping(value = "/api/devices/me", consumes = MediaType.APPLICATION_JSON_VALUE)
	public DeviceUpdatedResponse update(
			@AuthenticationPrincipal AuthUser user,
			@Valid @RequestBody DeviceUpdateRequest request) {

		log.info("Device push update received");

		DeviceUpdateCommand command = request.toCommand();
		deviceService.updatePush(user, command);

		return DeviceUpdatedResponse.success();
	}
}
