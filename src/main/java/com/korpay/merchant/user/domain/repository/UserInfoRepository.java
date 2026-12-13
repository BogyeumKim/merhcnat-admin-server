package com.korpay.merchant.user.domain.repository;

import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.UserInfo;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 사용자 부가정보(user_info) 저장소. 조건부 UPDATE 는 동시 요청 경합을 막고, 반영 여부를 boolean 으로 돌려준다. */
public interface UserInfoRepository {

	/** 없으면 기본값으로 생성하고 조회. 로그인 1단계(id/pw 통과)에서만 부른다(잠금 기록 {@link #markLocked} 외에 행을 만드는 유일한 곳) */
	UserInfo findOrCreate(String userId);

	/** 조회만 한다(행을 만들지 않는다). 로그인 1단계를 거친 사용자는 행이 있다 */
	Optional<UserInfo> find(String userId);

	/** 이 기기가 등록된 사용자 아이디. 없으면 null */
	@Nullable String findUserIdByDeviceId(String deviceId);

	/** 계정 잠금 시각 기록(잠금 화면 표시용). 행이 없으면 잠금 시각만 담아 만든다(비밀번호를 맞힌 적 없이 잠긴 사용자) */
	void markLocked(String userId, LocalDateTime at);

	// ── MFA 챌린지 (일회용, 최신 1개만 유효) ──
	/** 새 챌린지 jti·유효 시각 저장. 이전 챌린지는 무효, 발송 횟수 0, 이전 로그인의 OTP 폐기 */
	void issueChallenge(String userId, String jti, LocalDateTime expiresAt);

	/** jti 가 현재 값일 때만 소진. 소진했으면 true */
	boolean consumeMfa(String userId, String jti);

	// ── SMS/카카오 OTP (사용자당 1개, 해시만 저장) ──
	void saveOtp(String userId, String codeHash, String channel, LocalDateTime expiresAt, LocalDateTime sentAt);

	/**
	 * OTP 발송 1회 예약(UPDATE 한 문장, 동시 요청 중 1건만 통과): 챌린지(jti)가 그대로이고 챌린지당 상한(수단 합산) 안이면
	 * 발송 횟수 +1, 챌린지 유효 시각을 challengeExtendedUntil 로 연장한다.
	 *
	 * @return 예약했으면 true
	 */
	boolean reserveOtpSend(String userId, String jti, int maxPerChallenge, LocalDateTime challengeExtendedUntil);

	/** 저장된 해시가 그대로일 때만 비움(1회용). 성공하면 true */
	boolean consumeOtp(String userId, String codeHash);

	// ── TOTP / 로그인 ──
	void updateLastTotpStep(String userId, long step);

	/** 인증에 성공한 수단 기록(다음 로그인의 "최근 사용" 표시용) */
	void updateLastOtpChannel(String userId, String channel);

	void markLogin(String userId, LocalDateTime at);

	/**
	 * 분석 사용자 ID(사용자마다 고정된 무작위 값)를 돌려준다. 아직 없으면 candidate 를 저장한다 — 비어 있을 때만 쓰는 조건부 UPDATE 한 문장 뒤
	 * 다시 읽으므로, 동시에 완료된 로그인도 같은 값 하나로 모인다. 이미 있으면 그대로 둔다(재설치·기기 변경과 무관).
	 *
	 * @throws IllegalStateException user_info 행이 없을 때(로그인 1단계에서 만들어지므로 완료 시점에는 항상 있다)
	 */
	String ensureAnalyticsId(String userId, String candidate);

	// ── 기기 (1 사용자 = 1 기기 = 1 사용자) ──
	/**
	 * 로그인 완료 때 기기 등록(한 트랜잭션).
	 * <ol>
	 *   <li>이 기기를 쓰던 다른 사용자의 기기 정보(푸시 토큰·비밀키·생체 키)를 비운다.</li>
	 *   <li>이 사용자의 기기·비밀키를 새 값으로 쓴다. 다른 기기로 바뀌었으면 푸시 토큰·생체 키를 비우고, 같은 기기면 유지한다.</li>
	 * </ol>
	 *
	 * @param deviceSecretHash 새로 발급한 기기 비밀키의 해시
	 */
	void registerDevice(String userId, DeviceInfo device, String deviceSecretHash);

	// ── 생체 로그인 키 (등록 기기 1대에 1개) ──
	/**
	 * 생체 로그인 공개키 저장(재등록은 덮어씀). UPDATE 한 문장이고 아래가 모두 확인한 값 그대로일 때만 저장한다.
	 * <ul>
	 *   <li>등록 기기 ID·기기 비밀키 해시</li>
	 *   <li>user.login_type 이 MESSAGE(1·2)</li>
	 *   <li>생체 키 ID 가 등록 챌린지 발급 때 값(null = 미등록) — 해제 뒤 늦게 온 등록이 키를 되살리지 않게</li>
	 * </ul>
	 *
	 * @return 저장했으면 true
	 */
	boolean enrollBiometric(String userId, String deviceId, String deviceSecretHash, @Nullable String expectedKeyId,
			BiometricKeyRecord key, LocalDateTime now);

	/** 생체 로그인 키를 지운다(이미 없어도 성공) */
	void clearBiometric(String userId);

	/**
	 * 생체 인증에 쓴 키가 아직 이 기기에 등록돼 있을 때만 사용 시각 기록(조건부 UPDATE 한 문장).
	 * 검증 중에 해제·기기 변경·재등록이 있었으면 false.
	 */
	boolean markBiometricUsed(String userId, String deviceId, String deviceSecretHash, String keyId, LocalDateTime at);

	/** 저장할 생체 키 값. */
	@Getter
	@EqualsAndHashCode
	@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
	final class BiometricKeyRecord {
		/** 공개키(SPKI) SHA-256 hex */
		private final String keyId;
		/** SPKI base64url */
		private final String publicKey;
		/** IOS | ANDROID */
		private final String platform;
	}

	/** 현재 등록 기기의 푸시 토큰 저장(같은 토큰이 다른 사용자에 남아 있으면 해제). 등록 기기가 아니면 false */
	boolean updatePush(String userId, String deviceId, @Nullable String expoPushToken, LocalDateTime now);

	/** 현재 등록 기기의 푸시 토큰 삭제(알림 권한 꺼짐, 이미 비어 있어도 성공). 등록 기기가 아니면 false */
	boolean clearPush(String userId, String deviceId, LocalDateTime now);
}
