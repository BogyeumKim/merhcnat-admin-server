package com.korpay.merchant.user.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository.BiometricKeyRecord;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserEntity;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserInfoEntity;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserInfoMapper;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserMapper;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 로컬 DB 에 임시 사용자를 만들어 OTP·챌린지 컬럼 갱신을 확인한다(끝나면 삭제, user_info 는 cascade). */
@ActiveProfiles("local") // DB·Redis 접속 정보와 테스트용 비밀 값은 application-local.yaml 에 있다
@SpringBootTest
class UserInfoRepositoryImplTest {

	private static final String USER_ID = "zz_otp_repo_test";
	private static final String OTHER_USER_ID = "zz_otp_repo_test2";
	private static final DeviceInfo BIO_DEVICE = DeviceInfo.of("zz-bio-device-1", "ANDROID", null, null, null);
	private static final BiometricKeyRecord BIO_KEY = BiometricKeyRecord.of("a".repeat(64), "pk", "ANDROID");
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 12, 0);

	@Autowired
	UserMapper userMapper;

	@Autowired
	UserInfoRepository infos;

	@Autowired
	UserInfoMapper infoMapper;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		ensureAnalyticsIdColumn();
		userMapper.deleteById(USER_ID);
		userMapper.deleteById(OTHER_USER_ID);
		infoMapper.deleteById(USER_ID);
		infoMapper.deleteById(OTHER_USER_ID);
		insertUser(USER_ID, 1);
	}

	@AfterEach
	void tearDown() {
		userMapper.deleteById(USER_ID);
		userMapper.deleteById(OTHER_USER_ID);
		infoMapper.deleteById(USER_ID);
		infoMapper.deleteById(OTHER_USER_ID);
	}

	private void insertUser(String userId, int loginType) {
		UserEntity user = UserEntity.with()
				.userId(userId)
				.loginType(loginType)
				.create();
		userMapper.insert(user);
		infos.findOrCreate(userId);
	}

	/** 로컬 user_info 에 analytics_id 가 없으면 ddl_user_info.sql 하단 ALTER(2026-12-13)와 같은 문장을 적용한다 */
	private void ensureAnalyticsIdColumn() {
		Integer columns = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS"
				+ " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_info' AND COLUMN_NAME = 'analytics_id'", Integer.class);
		if (columns != null && columns == 0) {
			jdbc.execute("ALTER TABLE user_info"
					+ " ADD COLUMN analytics_id char(36) NULL COMMENT '분석(Firebase Analytics) 사용자 ID: 사용자마다 고정된 무작위 UUID v4'"
					+ " AFTER expo_push_token_updated_at,"
					+ " ADD CONSTRAINT uq_user_info_analytics_id UNIQUE (analytics_id)");
		}
	}

	@Test
	@DisplayName("분석 사용자 ID: 비어 있으면 후보를 저장하고, 이미 있으면 다른 후보로 다시 불러도 처음 값을 그대로 돌려준다")
	void ensureAnalyticsIdKeepsFirstValue() {
		String first = "00000000-0000-4000-8000-00000000aa01";
		String second = "00000000-0000-4000-8000-00000000aa02";

		assertThat(infos.ensureAnalyticsId(USER_ID, first)).isEqualTo(first);
		assertThat(infos.ensureAnalyticsId(USER_ID, second)).isEqualTo(first); // 동시에 완료된 두 번째 로그인도 같은 값으로 모인다
		assertThat(infoMapper.selectById(USER_ID).getAnalyticsId()).isEqualTo(first);
	}

	@Test
	@DisplayName("분석 사용자 ID 는 사용자마다 달라야 한다(UNIQUE), user_info 행이 없으면 IllegalStateException")
	void analyticsIdIsUniqueAndNeedsRow() {
		String value = "00000000-0000-4000-8000-00000000aa03";
		insertUser(OTHER_USER_ID, 1);
		infos.ensureAnalyticsId(USER_ID, value);

		assertThatThrownBy(() -> infos.ensureAnalyticsId(OTHER_USER_ID, value)).isInstanceOf(DuplicateKeyException.class);
		assertThatThrownBy(() -> infos.ensureAnalyticsId("zz_no_such_info_row", value)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("생체 키 저장은 확인한 기기·비밀키 해시·MESSAGE 유형일 때만(조건부 UPDATE), 맞으면 덮어쓴다")
	void enrollBiometricIsConditional() {
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");

		assertThat(infos.enrollBiometric(USER_ID, "zz-other-device", "secret-hash-1", null, BIO_KEY, NOW)).isFalse();
		assertThat(infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-old", null, BIO_KEY, NOW)).isFalse();
		assertThat(infos.findOrCreate(USER_ID).hasBiometricKey()).isFalse();

		assertThat(infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, BIO_KEY, NOW)).isTrue();
		assertThat(infos.findOrCreate(USER_ID).getBioPublicKey()).isEqualTo("pk");

		userMapper.update(null, Wrappers.lambdaUpdate(UserEntity.class).eq(UserEntity::getUserId, USER_ID).set(UserEntity::getLoginType, 0));
		assertThat(infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", BIO_KEY.getKeyId(), BIO_KEY, NOW)).isFalse();
	}

	@Test
	@DisplayName("같은 기기로 다시 로그인(OTP 재통과로 비밀키 재발급 포함)하면 생체 키 유지, 다른 기기로 바뀌면 지운다")
	void registerDeviceKeepsBioOnSameDeviceOnly() {
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");
		infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, BIO_KEY, NOW);

		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-2");
		assertThat(infos.findOrCreate(USER_ID).hasBiometricKey()).isTrue();

		infos.registerDevice(USER_ID, DeviceInfo.of("zz-bio-device-2", "IOS", null, null, null), "secret-hash-3");
		assertThat(infos.findOrCreate(USER_ID).hasBiometricKey()).isFalse();
	}

	@Test
	@DisplayName("device_id 는 UNIQUE: ① 정리 없이 같은 기기 ID 를 두 행에 쓰면 DuplicateKeyException(로그인 완료의 재시도 대상)")
	void deviceIdIsUnique() {
		insertUser(OTHER_USER_ID, 1);
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");

		assertThatThrownBy(() -> infoMapper.update(null, Wrappers.lambdaUpdate(UserInfoEntity.class)
				.eq(UserInfoEntity::getUserId, OTHER_USER_ID).set(UserInfoEntity::getDeviceId, BIO_DEVICE.getDeviceId()))).isInstanceOf(DuplicateKeyException.class);
	}

	@Test
	@DisplayName("다른 사용자가 이 기기로 로그인하면 이전 사용자의 기기·생체 키를 함께 비운다")
	void deviceTakeoverClearsPreviousOwnerBio() {
		insertUser(OTHER_USER_ID, 1);
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");
		infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, BIO_KEY, NOW);

		infos.registerDevice(OTHER_USER_ID, BIO_DEVICE, "secret-hash-x");

		UserInfo previous = infos.findOrCreate(USER_ID);
		assertThat(previous.getDeviceId()).isNull();
		assertThat(previous.hasBiometricKey()).isFalse();
		assertThat(infos.findOrCreate(OTHER_USER_ID).hasBiometricKey()).isFalse();
	}

	@Test
	@DisplayName("생체 키 저장은 챌린지 발급 때 키 ID 가 그대로일 때만: 그 사이 해제됐으면 늦게 온 등록이 되살리지 않는다")
	void enrollBiometricComparesKeyIdAtChallenge() {
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");
		infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, BIO_KEY, NOW);
		infos.clearBiometric(USER_ID);

		BiometricKeyRecord newKey = BiometricKeyRecord.of("b".repeat(64), "pk2", "ANDROID");
		assertThat(infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", BIO_KEY.getKeyId(), newKey, NOW)).isFalse();
		assertThat(infos.findOrCreate(USER_ID).hasBiometricKey()).isFalse();

		assertThat(infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, newKey, NOW)).isTrue();
		assertThat(infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", newKey.getKeyId(), BIO_KEY, NOW)).isTrue();
		assertThat(infos.findOrCreate(USER_ID).getBioKeyId()).isEqualTo(BIO_KEY.getKeyId());
	}

	@Test
	@DisplayName("생체 사용 기록은 그 키·기기·비밀키 해시가 그대로일 때만(해제·다른 키·다른 비밀키면 false)")
	void markBiometricUsedIsConditional() {
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");
		infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, BIO_KEY, NOW);
		String deviceId = BIO_DEVICE.getDeviceId();

		assertThat(infos.markBiometricUsed(USER_ID, deviceId, "secret-hash-1", "c".repeat(64), NOW)).isFalse();
		assertThat(infos.markBiometricUsed(USER_ID, deviceId, "secret-hash-old", BIO_KEY.getKeyId(), NOW)).isFalse();
		assertThat(infos.markBiometricUsed(USER_ID, deviceId, "secret-hash-1", BIO_KEY.getKeyId(), NOW)).isTrue();

		infos.clearBiometric(USER_ID);
		assertThat(infos.markBiometricUsed(USER_ID, deviceId, "secret-hash-1", BIO_KEY.getKeyId(), NOW)).isFalse();
	}

	@Test
	@DisplayName("생체 키 해제는 멱등")
	void clearBiometricIsIdempotent() {
		infos.registerDevice(USER_ID, BIO_DEVICE, "secret-hash-1");
		infos.enrollBiometric(USER_ID, BIO_DEVICE.getDeviceId(), "secret-hash-1", null, BIO_KEY, NOW);

		infos.clearBiometric(USER_ID);
		infos.clearBiometric(USER_ID);

		assertThat(infos.findOrCreate(USER_ID).hasBiometricKey()).isFalse();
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
		// 같은 값으로 다시 써도 true: 조건에 맞은 행 수 기준(URL 에 useAffectedRows=true 를 넣으면 깨진다)
		assertThat(infos.clearPush(USER_ID, "zz-push-device", NOW.plusMinutes(2))).isTrue();
	}

	@Test
	@DisplayName("비밀번호를 맞힌 적 없어 행이 없는 사용자도 잠금 시각이 기록된다(행을 만들어 기록)")
	void markLockedCreatesMissingRow() {
		UserEntity user = UserEntity.with()
				.userId(OTHER_USER_ID)
				.loginType(1)
				.create();
		userMapper.insert(user); // user_info 행 없음

		infos.markLocked(OTHER_USER_ID, NOW);
		assertThat(infos.find(OTHER_USER_ID).map(UserInfo::getLockedAt)).contains(NOW);

		infos.markLocked(OTHER_USER_ID, NOW.plusMinutes(1)); // 행이 있으면 UPDATE
		assertThat(infos.find(OTHER_USER_ID).map(UserInfo::getLockedAt)).contains(NOW.plusMinutes(1));
	}
}
