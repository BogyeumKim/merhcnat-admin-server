package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.BiometricPurpose;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.support.IdMasking;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.logging.RequestLogContext;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.DeviceState;
import com.korpay.merchant.user.domain.model.LoginType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 로그인 1단계: id/pw + 기기정보 검증(비밀번호는 이 단계에서만 받는다). 통과하면 항상 MFA_REQUIRED(200)이고 실패만 4xx 예외다.
 * 2단계 인증은 OTP(otp/send·otp/verify), 또는 생체 키가 등록된 이 기기(loginType=MESSAGE + 기기 비밀키 일치)면 생체 서명(biometric/verify)도 쓸 수 있다.
 * 임시·만료 비밀번호 안내(PASSWORD_CHANGE_REQUIRED)는 2단계 인증 뒤에 한다(OtpVerifyService·BiometricVerifyService).
 * 실패 횟수가 롤백되면 안 되므로 흐름 전체를 트랜잭션으로 묶지 않는다.
 */
@Service
@RequiredArgsConstructor
public class LoginService {

	private final UserRepository users;
	private final UserInfoRepository infos;
	private final AccountLockService accountLock;
	private final ChallengeService challenges;
	private final BiometricChallengeService biometricChallenges;
	private final DeviceIntegrityService integrity;

	/** id/pw 가 맞으면 2단계 인증 안내(MFA_REQUIRED)를 반환한다. */
	public LoginStep login(LoginCommand cmd) {
		DeviceInfo device = cmd.getDevice();
		String maskedUserId = IdMasking.mask(cmd.getUserId());
		String deviceIdHash = Sha256.hex(device.getDeviceId());
		AuthAuditContext.subject(maskedUserId, deviceIdHash);
		RequestLogContext.loginUser(cmd.getUserId());

		// ── [0단계] 기기 무결성: id/pw 보다 먼저 확인해 차단 기기는 아이디 존재·시도 횟수에 닿지 않는다 ──
		integrity.check(device, cmd.getIntegrity());

		// ── [1단계] 계정: id/pw → 이용 가능 → 로그인 유형 ──
		User user = authenticate(cmd.getUserId(), cmd.getPassword());
		LoginType type = user.loginType().orElseThrow(() -> new BusinessException(AuthErrorCode.UNSUPPORTED_LOGIN_TYPE));
		UserInfo info = infos.findOrCreate(user.getUserId()); // user_info 행을 만드는 유일한 곳(이후 단계는 조회만 한다)

		// ── [2단계] 2단계 인증 안내: OTP 는 항상, 생체는 이 기기에 생체 키가 등록돼 있을 때만 ──
		return mfaRequired(user, info, type, device, cmd.getDeviceSecret());
	}

	/**
	 * id/pw 검증. 없는 아이디·틀린 비밀번호·삭제 계정은 status/code/data 까지 똑같은 401 로 응답하고,
	 * 없는 아이디도 같은 처리 단계를 거쳐 응답 시간으로도 아이디 존재를 알 수 없게 한다.
	 * 잠금(400 ACCOUNT_LOCKED)은 잠긴 계정이면 항상, 정지(400 ACCOUNT_SUSPENDED)는 비밀번호가 맞았을 때만 알려 준다.
	 */
	private User authenticate(String userId, String password) {
		Optional<User> found = users.findById(userId);
		if (found.isEmpty()) {
			throw accountLock.unknownUser(userId, password);
		}
		User user = found.get();
		accountLock.verifyLoginPassword(user, password);
		accountLock.checkUsable(user);
		return user; // 실패 횟수는 최종 로그인 성공 때 0 으로 초기화한다
	}

	/**
	 * 2단계 인증용 챌린지를 발급하고 사용 가능한 수단을 안내한다.
	 * 연락처가 하나도 없으면 channels 를 빈 목록으로 내려준다(이후 otp/send 는 400 OTP_CHANNEL_INVALID).
	 */
	private LoginStep.MfaRequired mfaRequired(User user, UserInfo info, LoginType type, DeviceInfo device, @Nullable String deviceSecret) {
		List<OtpChannel> available = OtpChannel.availableFor(type, user);
		ChallengeService.IssuedMfa mfa = challenges.issueMfa(user.getUserId(), device);
		BiometricChallengeResult biometric = biometricOffer(user, info, type, device, deviceSecret, mfa.getJti());
		DeviceNotice notice = deviceNotice(user.getUserId(), info, device);
		List<ChannelOption> channels = channelOptions(available, user);
		OtpChannel lastUsedChannel = lastUsedChannel(info, available);
		MfaChallenge challenge = MfaChallenge.with()
				.userId(user.getUserId())
				.loginType(type.getCode())
				.userType(user.getUserType())
				.deviceState(notice.getState())
				.channels(channels)
				.lastUsedChannel(lastUsedChannel)
				.challengeToken(mfa.getToken())
				.biometric(biometric)
				.registeredUserIdMasked(notice.getRegisteredUserIdMasked())
				.deviceRegisteredToOtherAccount(notice.getRegisteredToOtherAccount())
				.create();
		return new LoginStep.MfaRequired(challenge);
	}

	/**
	 * 생체 2단계 인증 챌린지. loginType=MESSAGE 이고 기기 비밀키가 맞는 등록 기기에 생체 키가 있을 때만 발급하고, 그 외에는 null(응답에서 제외).
	 * 이 로그인 시도(MFA jti)·사용자·기기에 묶여 biometric/verify 에서만 한 번 쓸 수 있다.
	 */
	private @Nullable BiometricChallengeResult biometricOffer(User user, UserInfo info, LoginType type, DeviceInfo device,
			@Nullable String deviceSecret, String mfaJti) {
		boolean available = type == LoginType.MESSAGE
				&& info.isTrustedDevice(device.getDeviceId(), deviceSecret)
				&& info.hasBiometricKey();
		if (!available) {
			return null;
		}
		String deviceIdHash = Sha256.hex(device.getDeviceId());
		return biometricChallenges.issue(BiometricPurpose.LOGIN, deviceIdHash, user.getUserId(), mfaJti, info.getBioKeyId());
	}

	/** 수단별 마스킹된 수신처 */
	private static List<ChannelOption> channelOptions(List<OtpChannel> available, User user) {
		return available.stream().map(channel -> ChannelOption.of(channel, user)).toList();
	}

	/** 마지막으로 성공한 수단. 지금은 쓸 수 없는 수단(연락처 삭제 등)이면 null */
	private static @Nullable OtpChannel lastUsedChannel(UserInfo info, List<OtpChannel> available) {
		String last = info.getLastOtpChannel();
		return last == null ? null : OtpChannel.parse(last).filter(available::contains).orElse(null);
	}

	/**
	 * 기기 안내 정보. MATCH: 이 사용자에 등록된 기기와 같음(비밀키 일치와 무관) / NONE: 최초
	 * / CHANGED: 본인의 다른 기기가 등록돼 있음 → 본인 아이디(마스킹), 이 기기가 다른 계정 소유 → 다른 계정 표시만
	 * (그 계정 아이디는 마스킹해도 내려주지 않는다 — 기기 ID 를 바꿔 보내 남의 아이디 일부를 알아내지 못하게, 사용자 결정 2026-12-10)
	 */
	private DeviceNotice deviceNotice(String userId, UserInfo info, DeviceInfo device) {
		if (info.hasDevice(device.getDeviceId())) {
			return DeviceNotice.of(DeviceState.MATCH);
		}
		String owner = infos.findUserIdByDeviceId(device.getDeviceId());
		if (owner != null && !owner.equals(userId)) {
			return new DeviceNotice(DeviceState.CHANGED, null, Boolean.TRUE);
		}
		if (info.getDeviceId() != null) {
			return new DeviceNotice(DeviceState.CHANGED, IdMasking.mask(userId), null);
		}
		return DeviceNotice.of(DeviceState.NONE);
	}

	/** MFA 안내에 실을 기기 상태와 부가 표시(응답에서 null 은 제외된다) */
	@Getter
	@AllArgsConstructor
	private static final class DeviceNotice {
		private final DeviceState state;
		private final @Nullable String registeredUserIdMasked;
		private final @Nullable Boolean registeredToOtherAccount;

		static DeviceNotice of(DeviceState state) {
			return new DeviceNotice(state, null, null);
		}
	}
}
