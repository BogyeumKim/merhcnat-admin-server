package com.korpay.merchant.user.infrastructure.persistence;

import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserInfoEntity;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserInfoMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** user_info 저장소(MyBatis-Plus). 조건은 Lambda 래퍼로 써서 컬럼 오타를 컴파일 단계에서 잡는다. */
@Repository
@RequiredArgsConstructor
class UserInfoRepositoryImpl implements UserInfoRepository {

	/** 생체 키 조건: 로그인 유형 MESSAGE(1, 기존 MMS SMS 2 포함). 상수 SQL(값 바인딩 없음) */
	private static final String MESSAGE_LOGIN_TYPE =
			"EXISTS (SELECT 1 FROM `user` u WHERE u.user_id = user_info.user_id AND u.login_type IN (1, 2))";

	private final UserInfoMapper mapper;

	@Override
	public UserInfo findOrCreate(String userId) {
		UserInfoEntity e = mapper.selectById(userId);
		if (e == null) {
			UserInfoEntity created = UserInfoEntity.with().userId(userId).create();
			try {
				mapper.insert(created); // null 필드는 건너뛰어 DB 기본값 적용
			} catch (DuplicateKeyException _) {
				// 동시 생성 경합: 이미 만들어졌으므로 아래에서 다시 조회
			}
			e = mapper.selectById(userId);
		}
		return toDomain(e);
	}

	@Override
	public Optional<UserInfo> find(String userId) {
		return Optional.ofNullable(mapper.selectById(userId)).map(UserInfoRepositoryImpl::toDomain);
	}

	@Override
	public @Nullable String findUserIdByDeviceId(String deviceId) {
		UserInfoEntity e = mapper.selectOne(Wrappers.lambdaQuery(UserInfoEntity.class)
				.eq(UserInfoEntity::getDeviceId, deviceId).last("limit 1"));
		return e == null ? null : e.getUserId();
	}

	@Override
	public void markLocked(String userId, LocalDateTime at) {
		if (mapper.update(null, byUser(userId).set(UserInfoEntity::getLockedAt, at)) == 1) {
			return;
		}
		// 비밀번호를 한 번도 맞히지 않아 행이 없는 사용자: 잠금 시각만 담아 만든다(잠기는 순간은 이미 계정 존재가 드러난 뒤)
		UserInfoEntity created = UserInfoEntity.with().userId(userId).lockedAt(at).create();
		try {
			mapper.insert(created);
		} catch (DuplicateKeyException _) {
			mapper.update(null, byUser(userId).set(UserInfoEntity::getLockedAt, at)); // 동시 생성 경합: 생긴 행에 기록
		}
	}

	@Override
	public void issueChallenge(String userId, String jti, LocalDateTime expiresAt) {
		// 이전 로그인에서 보낸 OTP 는 새 챌린지에서 쓸 수 없도록 함께 비운다
		mapper.update(null, byUser(userId)
				.set(UserInfoEntity::getMfaJti, jti).set(UserInfoEntity::getMfaExpiresAt, expiresAt)
				.set(UserInfoEntity::getOtpSendCount, 0)
				.set(UserInfoEntity::getOtpCodeHash, null).set(UserInfoEntity::getOtpChannel, null)
				.set(UserInfoEntity::getOtpExpiresAt, null));
	}

	@Override
	public boolean consumeMfa(String userId, String jti) {
		return mapper.update(null, byUser(userId).eq(UserInfoEntity::getMfaJti, jti)
				.set(UserInfoEntity::getMfaJti, null).set(UserInfoEntity::getMfaExpiresAt, null)) == 1;
	}

	@Override
	public void saveOtp(String userId, String codeHash, String channel, LocalDateTime expiresAt, LocalDateTime sentAt) {
		// 사용자당 유효 OTP 1개: 덮어쓰기로 이전 코드는 자동 폐기
		mapper.update(null, byUser(userId)
				.set(UserInfoEntity::getOtpCodeHash, codeHash).set(UserInfoEntity::getOtpChannel, channel)
				.set(UserInfoEntity::getOtpExpiresAt, expiresAt).set(UserInfoEntity::getOtpSentAt, sentAt));
	}

	@Override
	public boolean reserveOtpSend(String userId, String jti, int maxPerChallenge, LocalDateTime challengeExtendedUntil) {
		// 수단·코드는 여기서 바꾸지 않는다. saveOtp 가 해시·수단·만료를 한 문장으로 함께 바꿔 "새 수단 + 이전 코드" 조합이 생기지 않는다
		return mapper.update(null, byUser(userId)
				.setSql("otp_send_count = otp_send_count + 1") // 증감식은 컬럼 참조라 문자열(상수)로 둔다
				.set(UserInfoEntity::getMfaExpiresAt, challengeExtendedUntil)
				.eq(UserInfoEntity::getMfaJti, jti)
				.lt(UserInfoEntity::getOtpSendCount, maxPerChallenge)) == 1;
	}

	@Override
	public boolean consumeOtp(String userId, String codeHash) {
		return mapper.update(null, byUser(userId).eq(UserInfoEntity::getOtpCodeHash, codeHash)
				.set(UserInfoEntity::getOtpCodeHash, null).set(UserInfoEntity::getOtpChannel, null)
				.set(UserInfoEntity::getOtpExpiresAt, null)) == 1;
	}

	@Override
	public void updateLastTotpStep(String userId, long step) {
		mapper.update(null, byUser(userId).set(UserInfoEntity::getLastTotpStep, step));
	}

	@Override
	public void updateLastOtpChannel(String userId, String channel) {
		mapper.update(null, byUser(userId).set(UserInfoEntity::getLastOtpChannel, channel));
	}

	@Override
	public void markLogin(String userId, LocalDateTime at) {
		mapper.update(null, byUser(userId).set(UserInfoEntity::getLastLoginAt, at));
	}

	@Override
	public String ensureAnalyticsId(String userId, String candidate) {
		mapper.update(null, byUser(userId).isNull(UserInfoEntity::getAnalyticsId).set(UserInfoEntity::getAnalyticsId, candidate));
		UserInfoEntity e = mapper.selectOne(Wrappers.lambdaQuery(UserInfoEntity.class)
				.select(UserInfoEntity::getAnalyticsId).eq(UserInfoEntity::getUserId, userId));
		if (e == null || e.getAnalyticsId() == null) {
			throw new IllegalStateException("user_info row missing for analytics id");
		}
		return e.getAnalyticsId();
	}

	/** ①·② 는 한 트랜잭션(반쯤 바뀐 기기 정보 방지). */
	@Override
	@Transactional
	public void registerDevice(String userId, DeviceInfo d, String deviceSecretHash) {
		UserInfoEntity current = mapper.selectById(userId);
		boolean same = current != null && d.getDeviceId().equals(current.getDeviceId());
		if (!same) {
			// ① 이 기기를 쓰던 다른 사용자의 기기 정보·생체 키 비우기(이전 계정으로 푸시 오발송·생체 로그인 방지)
			mapper.update(null, clearBio(Wrappers.lambdaUpdate(UserInfoEntity.class))
					.eq(UserInfoEntity::getDeviceId, d.getDeviceId()).ne(UserInfoEntity::getUserId, userId)
					.set(UserInfoEntity::getDeviceId, null).set(UserInfoEntity::getDevicePlatform, null)
					.set(UserInfoEntity::getOsVersion, null).set(UserInfoEntity::getDeviceModel, null)
					.set(UserInfoEntity::getAppVersion, null)
					.set(UserInfoEntity::getExpoPushToken, null).set(UserInfoEntity::getExpoPushTokenUpdatedAt, null)
					.set(UserInfoEntity::getDeviceSecretHash, null));
		}
		// ② 이 사용자의 기기·비밀키를 새 값으로. 다른 기기로 바뀌면 푸시 토큰·생체 키도 비운다(같은 기기는 유지)
		LambdaUpdateWrapper<UserInfoEntity> w = byUser(userId)
				.set(UserInfoEntity::getDeviceId, d.getDeviceId()).set(UserInfoEntity::getDevicePlatform, d.getPlatform())
				.set(UserInfoEntity::getOsVersion, d.getOsVersion()).set(UserInfoEntity::getDeviceModel, d.getDeviceModel())
				.set(UserInfoEntity::getAppVersion, d.getAppVersion())
				.set(UserInfoEntity::getDeviceSecretHash, deviceSecretHash);
		if (!same) {
			w.set(UserInfoEntity::getExpoPushToken, null).set(UserInfoEntity::getExpoPushTokenUpdatedAt, null);
			clearBio(w);
		}
		mapper.update(null, w);
	}

	/** 다른 사용자 행의 같은 토큰 해제와 내 토큰 저장은 한 트랜잭션. */
	@Override
	@Transactional
	public boolean updatePush(String userId, String deviceId, @Nullable String expoPushToken, LocalDateTime now) {
		LambdaUpdateWrapper<UserInfoEntity> w = byUser(userId).eq(UserInfoEntity::getDeviceId, deviceId);
		if (expoPushToken != null) {
			// 같은 토큰이 다른 사용자 행에 남아 있으면 해제 (이전 소유자에게 오발송 방지)
			mapper.update(null, Wrappers.lambdaUpdate(UserInfoEntity.class)
					.eq(UserInfoEntity::getExpoPushToken, expoPushToken).ne(UserInfoEntity::getUserId, userId)
					.set(UserInfoEntity::getExpoPushToken, null));
			w.set(UserInfoEntity::getExpoPushToken, expoPushToken).set(UserInfoEntity::getExpoPushTokenUpdatedAt, now);
		}
		return mapper.update(null, w) == 1;
	}

	@Override
	public boolean clearPush(String userId, String deviceId, LocalDateTime now) {
		LambdaUpdateWrapper<UserInfoEntity> w = byUser(userId).eq(UserInfoEntity::getDeviceId, deviceId)
				.set(UserInfoEntity::getExpoPushToken, null)
				.set(UserInfoEntity::getExpoPushTokenUpdatedAt, now);
		return mapper.update(null, w) == 1; // MySQL 은 바뀐 값이 없어도 조건에 맞은 행 수를 돌려준다(이미 비어 있어도 1)
	}

	@Override
	public boolean enrollBiometric(String userId, String deviceId, String deviceSecretHash, @Nullable String expectedKeyId,
			BiometricKeyRecord key, LocalDateTime now) {
		LambdaUpdateWrapper<UserInfoEntity> w = byUser(userId)
				.eq(UserInfoEntity::getDeviceId, deviceId)
				.eq(UserInfoEntity::getDeviceSecretHash, deviceSecretHash)
				.apply(MESSAGE_LOGIN_TYPE);
		if (expectedKeyId == null) {
			w.isNull(UserInfoEntity::getBioKeyId);
		} else {
			w.eq(UserInfoEntity::getBioKeyId, expectedKeyId);
		}
		w.set(UserInfoEntity::getBioKeyId, key.getKeyId()).set(UserInfoEntity::getBioPublicKey, key.getPublicKey())
				.set(UserInfoEntity::getBioPlatform, key.getPlatform()).set(UserInfoEntity::getBioRegisteredAt, now)
				.set(UserInfoEntity::getBioLastUsedAt, null);
		return mapper.update(null, w) == 1;
	}

	@Override
	public void clearBiometric(String userId) {
		mapper.update(null, clearBio(byUser(userId)));
	}

	@Override
	public boolean markBiometricUsed(String userId, String deviceId, String deviceSecretHash, String keyId, LocalDateTime at) {
		LambdaUpdateWrapper<UserInfoEntity> w = byUser(userId)
				.eq(UserInfoEntity::getDeviceId, deviceId)
				.eq(UserInfoEntity::getDeviceSecretHash, deviceSecretHash)
				.eq(UserInfoEntity::getBioKeyId, keyId)
				.apply(MESSAGE_LOGIN_TYPE)
				.set(UserInfoEntity::getBioLastUsedAt, at);
		return mapper.update(null, w) == 1;
	}

	/** 생체 키 컬럼을 모두 비우는 SET 절을 덧붙인다 */
	private static LambdaUpdateWrapper<UserInfoEntity> clearBio(LambdaUpdateWrapper<UserInfoEntity> w) {
		return w.set(UserInfoEntity::getBioKeyId, null).set(UserInfoEntity::getBioPublicKey, null)
				.set(UserInfoEntity::getBioPlatform, null).set(UserInfoEntity::getBioRegisteredAt, null)
				.set(UserInfoEntity::getBioLastUsedAt, null);
	}

	/** 이 사용자 행을 고치는 UPDATE 조건 */
	private static LambdaUpdateWrapper<UserInfoEntity> byUser(String userId) {
		return Wrappers.lambdaUpdate(UserInfoEntity.class).eq(UserInfoEntity::getUserId, userId);
	}

	/** 엔티티 → 도메인(인증 판단에 필요한 값만) */
	private static UserInfo toDomain(UserInfoEntity e) {
		int otpSendCount = e.getOtpSendCount() == null ? 0 : e.getOtpSendCount();
		return UserInfo.with()
				.userId(e.getUserId())
				.deviceId(e.getDeviceId())
				.deviceSecretHash(e.getDeviceSecretHash())
				.bioPublicKey(e.getBioPublicKey())
				.bioKeyId(e.getBioKeyId())
				.lastTotpStep(e.getLastTotpStep())
				.mfaJti(e.getMfaJti())
				.mfaExpiresAt(e.getMfaExpiresAt())
				.otpCodeHash(e.getOtpCodeHash())
				.otpChannel(e.getOtpChannel())
				.otpExpiresAt(e.getOtpExpiresAt())
				.lockedAt(e.getLockedAt())
				.lastOtpChannel(e.getLastOtpChannel())
				.otpSendCount(otpSendCount)
				.create();
	}
}
