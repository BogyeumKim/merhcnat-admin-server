package com.app.demo.user.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** 로컬 DB 에 임시 사용자를 만들어 OTP·챌린지 컬럼 갱신을 확인한다(끝나면 삭제, user_info 는 cascade). */
@ActiveProfiles("local") // DB·Redis 접속 정보와 테스트용 비밀 값은 application-local.yaml 에 있다
@SpringBootTest
class UserInfoRepositoryImplTest {

	private static final String USER_ID = "zz_otp_repo_test";
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 12, 0);

	@Autowired
	UserMapper userMapper;

	@Autowired
	UserInfoRepository infos;

	@Autowired
	UserInfoMapper infoMapper;

	@BeforeEach
	void setUp() {
		userMapper.deleteById(USER_ID);
		UserEntity user = new UserEntity();
		user.setUserId(USER_ID);
		userMapper.insert(user);
		infos.findOrCreate(USER_ID);
	}

	@AfterEach
	void tearDown() {
		userMapper.deleteById(USER_ID);
	}

	@Test
	@DisplayName("새 챌린지를 발급하면 이전 로그인에서 보낸 OTP(해시·수단·만료)가 함께 비워진다")
	void newChallengeDiscardsPreviousOtp() {
		infos.issueChallenge(USER_ID, "jti-1", NOW.plusMinutes(5));
		infos.saveOtp(USER_ID, "hash-1", "SMS", NOW.plusMinutes(3), NOW);

		infos.issueChallenge(USER_ID, "jti-2", NOW.plusMinutes(5));

		UserInfo info = infos.findOrCreate(USER_ID);
		assertThat(info.getMfaJti()).isEqualTo("jti-2");
		assertThat(info.getOtpCodeHash()).isNull();
		assertThat(info.getOtpChannel()).isNull();
		assertThat(info.getOtpExpiresAt()).isNull();
	}

	@Test
	@DisplayName("발송 예약은 수단을 바꾸지 않는다: 수단과 코드는 saveOtp 가 함께 바꾼다")
	void reservationKeepsChannelUntilSave() {
		infos.issueChallenge(USER_ID, "jti-1", NOW.plusMinutes(5));
		infos.saveOtp(USER_ID, "hash-sms", "SMS", NOW.plusMinutes(3), NOW);

		boolean reserved = infos.reserveOtpSend(USER_ID, "jti-1", 5, NOW.plusMinutes(4));

		UserInfo info = infos.findOrCreate(USER_ID);
		assertThat(reserved).isTrue();
		assertThat(info.getOtpChannel()).isEqualTo("SMS");
		assertThat(info.getOtpCodeHash()).isEqualTo("hash-sms");
		assertThat(info.getOtpSendCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("알림 끔: 현재 등록 기기의 푸시 토큰을 지우고 갱신 시각을 남긴다. 다른 기기 ID 면 false, 이미 비어 있어도 true")
	void clearPushRemovesTokenOfRegisteredDevice() {
		DeviceInfo device = DeviceInfo.of("zz-push-device", "android", "14", "test", "1.0.0");
		infos.registerDevice(USER_ID, device, null);
		infos.updatePush(USER_ID, "zz-push-device", "ExponentPushToken[zz-clear-test]", NOW);

		assertThat(infos.clearPush(USER_ID, "other-device", NOW.plusMinutes(1))).isFalse();
		assertThat(infoMapper.selectById(USER_ID).getExpoPushToken()).isEqualTo("ExponentPushToken[zz-clear-test]");

		assertThat(infos.clearPush(USER_ID, "zz-push-device", NOW.plusMinutes(1))).isTrue();
		UserInfoEntity cleared = infoMapper.selectById(USER_ID);
		assertThat(cleared.getExpoPushToken()).isNull();
		assertThat(cleared.getExpoPushTokenUpdatedAt()).isEqualTo(NOW.plusMinutes(1));

		assertThat(infos.clearPush(USER_ID, "zz-push-device", NOW.plusMinutes(2))).isTrue();
	}
}
