package com.korpay.merchant.user.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.exception.UserErrorCode;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 푸시 토큰 갱신: 토큰의 기기 = 등록 기기, 기기 비밀키 일치, 푸시 토큰 형식. */
class DeviceServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String DEVICE_ID = "device-1";
	private static final String SECRET = "device-secret";
	private static final String PUSH = "ExponentPushToken[abc]";

	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final DeviceService service =
			new DeviceService(infos, Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul")));

	@Test
	@DisplayName("토큰의 기기가 등록 기기가 아니거나 user_info 가 없으면 400 DEVICE_NOT_FOUND")
	void deviceMismatch() {
		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));
		assertError(() -> service.updatePush(auth(Sha256.hex("other-device")), command(SECRET)), UserErrorCode.DEVICE_NOT_FOUND);

		given(infos.find(USER_ID)).willReturn(Optional.empty());
		assertError(() -> service.updatePush(auth(Sha256.hex(DEVICE_ID)), command(SECRET)), UserErrorCode.DEVICE_NOT_FOUND);
	}

	@Test
	@DisplayName("기기 비밀키가 틀리면 400 DEVICE_NOT_VERIFIED 이고 저장하지 않는다")
	void wrongSecret() {
		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));

		assertError(() -> service.updatePush(auth(Sha256.hex(DEVICE_ID)), command("wrong")), UserErrorCode.DEVICE_NOT_VERIFIED);
		verify(infos, never()).updatePush(any(), any(), any(), any());
	}

	@Test
	@DisplayName("기기 해시가 없는 토큰은 400 DEVICE_REQUIRED, 형식이 틀린 푸시 토큰은 400 PUSH_TOKEN_INVALID")
	void tokenAndPushFormat() {
		assertError(() -> service.updatePush(auth(null), command(SECRET)), UserErrorCode.DEVICE_NOT_IN_TOKEN);

		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));
		DeviceUpdateCommand badPush = DeviceUpdateCommand.with().deviceSecret(SECRET).expoPushToken("abc").create();
		assertError(() -> service.updatePush(auth(Sha256.hex(DEVICE_ID)), badPush), UserErrorCode.PUSH_TOKEN_INVALID);
	}

	@Test
	@DisplayName("등록 기기 + 비밀키 일치면 푸시 토큰을 저장한다")
	void updates() {
		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));
		given(infos.updatePush(eq(USER_ID), eq(DEVICE_ID), eq(PUSH), any())).willReturn(true);

		service.updatePush(auth(Sha256.hex(DEVICE_ID)), command(SECRET));

		verify(infos).updatePush(eq(USER_ID), eq(DEVICE_ID), eq(PUSH), any());
	}

	@Test
	@DisplayName("알림 끔(pushEnabled=false)이면 등록 기기의 푸시 토큰을 지운다")
	void clearsPushWhenDisabled() {
		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));
		given(infos.clearPush(eq(USER_ID), eq(DEVICE_ID), any())).willReturn(true);
		DeviceUpdateCommand off = DeviceUpdateCommand.with().deviceSecret(SECRET).pushEnabled(false).create();

		service.updatePush(auth(Sha256.hex(DEVICE_ID)), off);

		verify(infos).clearPush(eq(USER_ID), eq(DEVICE_ID), any());
		verify(infos, never()).updatePush(any(), any(), any(), any());
	}

	@Test
	@DisplayName("알림 끔도 기기 검증을 똑같이 거친다: 비밀키가 틀리면 400 DEVICE_NOT_VERIFIED 이고 지우지 않는다")
	void clearRequiresVerifiedDevice() {
		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));
		DeviceUpdateCommand off = DeviceUpdateCommand.with().deviceSecret("wrong").pushEnabled(false).create();

		assertError(() -> service.updatePush(auth(Sha256.hex(DEVICE_ID)), off), UserErrorCode.DEVICE_NOT_VERIFIED);
		verify(infos, never()).clearPush(any(), any(), any());
	}

	@Test
	@DisplayName("pushEnabled=true + 토큰은 저장, 둘 다 생략하면 아무것도 바꾸지 않는다")
	void enabledSavesAndOmittedKeeps() {
		given(infos.find(USER_ID)).willReturn(Optional.of(registered()));
		given(infos.updatePush(eq(USER_ID), eq(DEVICE_ID), eq(PUSH), any())).willReturn(true);

		DeviceUpdateCommand on = DeviceUpdateCommand.with().deviceSecret(SECRET).expoPushToken(PUSH).pushEnabled(true).create();
		service.updatePush(auth(Sha256.hex(DEVICE_ID)), on);
		verify(infos).updatePush(eq(USER_ID), eq(DEVICE_ID), eq(PUSH), any());

		DeviceUpdateCommand nothing = DeviceUpdateCommand.with().deviceSecret(SECRET).create();
		service.updatePush(auth(Sha256.hex(DEVICE_ID)), nothing);
		verify(infos, times(1)).updatePush(any(), any(), any(), any());
		verify(infos, never()).clearPush(any(), any(), any());
	}

	private static UserInfo registered() {
		return UserInfo.with().userId(USER_ID).deviceId(DEVICE_ID).deviceSecretHash(Sha256.hex(SECRET)).create();
	}

	private static AuthUser auth(String deviceIdHash) {
		return AuthUser.with().userId(USER_ID).deviceIdHash(deviceIdHash).jti("jti")
				.expiresAt(Instant.parse("2026-11-30T00:00:00Z")).create();
	}

	private static DeviceUpdateCommand command(String secret) {
		return DeviceUpdateCommand.with().deviceSecret(secret).expoPushToken(PUSH).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
