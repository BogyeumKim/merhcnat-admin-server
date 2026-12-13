package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import com.korpay.merchant.auth.infrastructure.otp.OtpHasher;
import com.korpay.merchant.auth.infrastructure.otp.TotpVerifier;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.domain.policy.OtpChannelPolicy;
import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordChangeReason;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 로그인 2단계 – OTP 검증(TOTP/카카오/SMS/이메일). 통과하면 기기 등록 + Access-Token 발급,
 * 임시비밀번호·만료된 비밀번호면 비밀번호 변경 안내(PASSWORD_CHANGE_REQUIRED).
 * OTP 오류는 id/pw 오류와 같은 횟수에 합산되며, 실패 횟수가 롤백되면 안 되므로 이 흐름 전체를 트랜잭션으로 묶지 않는다.
 */
@Service
@RequiredArgsConstructor
public class OtpVerifyService {

	private final UserInfoRepository infos;
	private final TotpVerifier totp;
	private final OtpHasher hasher;
	private final OtpProperties otpProps;
	private final AccountLockService accountLock;
	private final ChallengeService challenges;
	private final LoginCompletion completion;
	private final PasswordChangePolicy passwordChangePolicy;
	private final Clock clock;

	public LoginStep verifyOtp(OtpVerifyCommand cmd) {
		// ── [1단계] 챌린지: 서명·만료 → 잠금·이용 가능 → 최신 jti ──
		Challenge ch = challenges.loadMfa(cmd.getChallengeToken());
		User user = ch.getUser();

		// ── [2단계] 수단: 로그인 유형 → 쓸 수 있는 수단 ──
		Optional<ErrorCode> channelRejection = OtpChannelPolicy.checkChannel(user, cmd.getChannel());
		if (channelRejection.isPresent()) {
			throw new BusinessException(channelRejection.orElseThrow());
		}
		OtpChannel channel = Objects.requireNonNull(cmd.getChannel()); // 정책이 null(알 수 없는 값)을 거절했다

		// ── [3단계] 검증: 코드 비교 → 챌린지 소진 ──
		if (channel == OtpChannel.TOTP) {
			verifyTotp(ch, cmd.getOtp());
		} else {
			verifyMessageOtp(ch, channel, cmd.getOtp());
		}
		challenges.consume(ch);
		infos.updateLastOtpChannel(user.getUserId(), channel.name());

		// ── [4단계] 완료: 비밀번호 변경 필요 → 로그인 완료 ──
		// 임시비밀번호·만료된 비밀번호: 새 비밀번호를 등록하기 전에는 로그인을 완료(Access-Token 발급/기기 등록)하지 않는다.
		DeviceInfo device = ch.getClaims().getDevice();
		Optional<PasswordChangeReason> changeReason = passwordChangePolicy.reasonFor(user);
		if (changeReason.isPresent()) {
			PasswordChangeChallenge challenge = challenges.issuePasswordChange(user.getUserId(), device, changeReason.get());
			return new LoginStep.PasswordChangeRequired(challenge);
		}
		return completion.completeVerified(user, device);
	}

	/** TOTP: 저장된 코드 없이 user.totp_secret 으로 현재 시각 기준 계산해 비교. 같은(또는 이전) time-step 재사용도 거부 */
	private void verifyTotp(Challenge ch, String otp) {
		if (isDevFixedCode(otp)) {
			return; // [개발용] 고정 OTP 와 일치하면 TOTP 계산/등록 여부와 무관하게 통과
		}
		User user = ch.getUser();
		String secret = user.getTotpSecret();
		if (secret == null || secret.isBlank()) {
			throw new BusinessException(AuthErrorCode.TOTP_NOT_ENROLLED);
		}
		long step = accountLock.verifySecretAndGet(user.getUserId(), () -> unusedTotpStep(ch, secret, otp), OtpVerifyService::otpInvalid);
		infos.updateLastTotpStep(user.getUserId(), step);
	}

	/** 코드가 맞고 아직 쓰지 않은 time-step 이면 그 step, 아니면 empty (같은·이전 step 재사용 거부) */
	private Optional<Long> unusedTotpStep(Challenge ch, String secret, String otp) {
		OptionalLong step = totp.verify(secret, otp);
		return step.isPresent() && !ch.getInfo().isTotpReplay(step.getAsLong()) ? Optional.of(step.getAsLong()) : Optional.empty();
	}

	/** 카카오/SMS/이메일: user_info 에 저장된 해시와 비교 후 1회용으로 소진 */
	private void verifyMessageOtp(Challenge ch, OtpChannel channel, String otp) {
		String userId = ch.getUser().getUserId();
		String stored = ch.getInfo().getOtpCodeHash();
		if (stored == null || !ch.getInfo().hasValidOtp(channel.name(), LocalDateTime.now(clock))) {
			throw new BusinessException(AuthErrorCode.OTP_EXPIRED);
		}
		accountLock.verifySecret(userId, () -> hasher.matches(userId, otp, stored), OtpVerifyService::otpInvalid);
		// 해시가 그대로일 때만 비워서, 동시 요청으로 같은 코드를 두 번 쓰지 못하게 한다(늦은 요청은 이미 쓴 코드로 본다).
		if (!infos.consumeOtp(userId, stored)) {
			throw new BusinessException(AuthErrorCode.OTP_EXPIRED);
		}
	}

	/** OTP 오류: 남은 시도 횟수를 data.remainingAttempts 로 알려준다 */
	private static BusinessException otpInvalid(int remaining) {
		return new BusinessException(AuthErrorCode.OTP_INVALID, ErrorData.remaining(remaining));
	}

	/** [개발용] 입력값이 설정된 고정 OTP 와 같은지 (설정이 없으면 항상 false) */
	private boolean isDevFixedCode(String otp) {
		return otpProps.hasDevFixedCode() && otp.equals(otpProps.getDevFixedCode());
	}
}
