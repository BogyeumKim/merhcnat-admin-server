package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;
import com.korpay.merchant.auth.infrastructure.biometric.BiometricProperties;

import com.korpay.merchant.auth.infrastructure.otp.OtpHasher;
import com.korpay.merchant.auth.infrastructure.redis.StepUpStore;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.domain.model.StepUpPurpose;
import com.korpay.merchant.auth.domain.model.StepUpSession;
import com.korpay.merchant.auth.domain.policy.OtpChannelPolicy;
import com.korpay.merchant.auth.infrastructure.otp.OtpSender;
import com.korpay.merchant.auth.support.ContactMasking;
import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.user.domain.model.LoginType;
import com.korpay.merchant.user.domain.model.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 본인 확인(step-up): 로그인한 사용자가 민감 작업(생체 키 등록) 전에 인증번호로 한 번 더 확인한다. Bearer 필요.
 * 시작 → 발송 → 확인 순서이고 모든 상태는 로그인 세션(Access-Token jti)에 묶여 세션이 바뀌면 함께 무효가 된다.
 * <ul>
 *   <li>2단계 인증 직후(Access-Token auth_time 뒤 auth.biometric.recent-auth-seconds 안)는 본인 확인 없이 통과한다(recent-auth).</li>
 *   <li>인증번호 오류는 로그인과 같은 실패 횟수에 합산하고(한도 도달 시 400 ACCOUNT_LOCKED + 세션 삭제), 성공하면 0 으로 되돌린다.</li>
 *   <li>발송은 세션당 otp.max-sends-per-challenge 회까지(다시 시작해도 줄지 않는다).</li>
 *   <li>성공 표시는 용도별로 한 번만 쓴다(GETDEL). 오류는 모두 400 이다(로그인 상태는 유지).</li>
 * </ul>
 * 실패 횟수가 롤백되면 안 되므로 트랜잭션으로 묶지 않는다.
 */
@Service
@RequiredArgsConstructor
public class StepUpService {

	/** 인증번호 만료 후에도 본인 확인을 이만큼 더 유지해 입력 도중 만료되지 않게 한다(로그인 MFA 챌린지와 같은 규칙) */
	private static final long GRACE_SECONDS = 60;

	/** 감사 로그 reason: recent-auth 통과 경로(2단계 인증 직후 / 본인 확인 성공 표시 소진) */
	private static final String RECENT_AUTH = "RECENT_AUTH";
	private static final String STEP_UP = "STEP_UP";

	private final StepUpStore store;
	private final OtpSender sender;
	private final OtpHasher hasher;
	private final OtpCodeGenerator codes;
	private final AccountLockService accountLock;
	private final OtpProperties otpProps;
	private final BiometricProperties bioProps;
	private final Clock clock;

	/** 로그인 직후이거나 본인 확인 성공 표시(이 용도, 한 번 소진)가 있어야 통과. 아니면 400 STEP_UP_REQUIRED */
	public void requireRecentAuth(AuthUser auth, StepUpPurpose purpose) {
		if (isRecentlyAuthenticated(auth)) {
			AuthAuditContext.reason(RECENT_AUTH); // 감사 로그: 어떤 경로로 통과했는지
			return; // 성공 표시는 건드리지 않는다(짧은 TTL 로 저절로 사라진다)
		}
		if (!store.consumeVerified(auth.getJti(), purpose)) {
			throw new BusinessException(AuthErrorCode.STEP_UP_REQUIRED);
		}
		AuthAuditContext.reason(STEP_UP);
	}

	/** 본인 확인 시작: 받을 수 있는 수단을 돌려주고 새로 시작한다(이전 인증번호 폐기, 발송 횟수는 유지) */
	public StepUpStartResult start(AuthUser auth) {
		User user = messageUser(auth);
		long now = nowSeconds();
		long ttl = otpProps.getChallengeTtlSeconds();
		store.save(auth.getJti(), StepUpSession.with().userId(user.getUserId()).startedAt(now).expiresAt(now + ttl).create(), Duration.ofSeconds(ttl));
		List<ChannelOption> channels = OtpChannel.availableFor(LoginType.MESSAGE, user).stream()
				.map(channel -> ChannelOption.of(channel, user))
				.toList();
		return StepUpStartResult.with().channels(channels).expiresInSeconds(ttl).create();
	}

	/** 인증번호 발송: 진행 중 확인 → 수단 → 발송 횟수 → 해시 저장 → 발송 */
	public StepUpSentResult send(AuthUser auth, StepUpSendCommand cmd) {
		StepUpSession session = activeSession(auth);
		User user = messageUser(auth);
		Optional<ErrorCode> channelRejection = OtpChannelPolicy.checkSendable(user, cmd.getChannel());
		if (channelRejection.isPresent()) {
			throw new BusinessException(channelRejection.orElseThrow());
		}
		OtpChannel channel = Objects.requireNonNull(cmd.getChannel()); // 정책이 null(알 수 없는 값)을 거절했다
		String destination = channel.contactOf(user).orElseThrow(() -> new BusinessException(AuthErrorCode.OTP_CHANNEL_INVALID));
		if (store.incrementSends(auth.getJti(), auth.getExpiresAt()) > otpProps.getMaxSendsPerChallenge()) {
			throw new BusinessException(AuthErrorCode.STEP_UP_SEND_LIMIT_EXCEEDED);
		}

		String code = codes.generate();
		saveOtp(auth.getJti(), session, hasher.hash(user.getUserId(), code));
		sender.send(channel, destination, code);
		return StepUpSentResult.with()
				.channel(channel)
				.maskedDestination(ContactMasking.mask(channel, destination))
				.expiresInSeconds(otpProps.getTtlSeconds())
				.resendAfterSeconds(otpProps.getResendHintSeconds())
				.create();
	}

	/**
	 * 인증번호 확인(예약 → 비교 → 성공 시 환불). 성공하면 진행 중 상태를 지우고(같은 번호 재사용 불가) 실패 횟수를 0 으로 되돌린 뒤
	 * 생체 등록용 성공 표시를 남긴다.
	 *
	 * @return 성공 표시 유효시간(초). 이 안에 등록 챌린지를 받아야 한다
	 */
	public long verify(AuthUser auth, StepUpVerifyCommand cmd) {
		messageUser(auth);
		StepUpSession session = activeSession(auth);
		String stored = session.getOtpHash();
		if (stored == null || session.getOtpExpiresAt() <= nowSeconds()) {
			throw new BusinessException(AuthErrorCode.STEP_UP_OTP_EXPIRED);
		}
		String userId = auth.getUserId();
		accountLock.verifySecret(userId, () -> hasher.matches(userId, cmd.getOtp(), stored),
				remaining -> new BusinessException(AuthErrorCode.STEP_UP_OTP_INVALID, ErrorData.remaining(remaining)));

		store.delete(auth.getJti());
		accountLock.clearFailCount(userId); // 그 사이 잠겼으면 풀지 않고 400 ACCOUNT_LOCKED(성공 표시도 남기지 않음)
		long ttl = bioProps.getRecentAuthSeconds();
		store.markVerified(auth.getJti(), StepUpPurpose.BIO_ENROLL, Duration.ofSeconds(ttl));
		return ttl;
	}

	/** 새 인증번호를 저장하고 유효 시각을 (인증번호 만료 + 60초)까지 연장한다. 줄이지 않고, 시작 + 절대 상한은 넘지 않는다 */
	private void saveOtp(String jti, StepUpSession session, String otpHash) {
		long now = nowSeconds();
		long otpExpiresAt = now + otpProps.getTtlSeconds();
		long cap = session.getStartedAt() + otpProps.getChallengeMaxSeconds();
		long expiresAt = Math.min(Math.max(session.getExpiresAt(), otpExpiresAt + GRACE_SECONDS), cap);
		store.save(jti, session.withOtp(otpHash, otpExpiresAt, expiresAt), Duration.ofSeconds(expiresAt - now));
	}

	/** 이 세션·이 사용자의 진행 중인 본인 확인. 없거나 끝났으면 400 STEP_UP_EXPIRED */
	private StepUpSession activeSession(AuthUser auth) {
		long now = nowSeconds();
		return store.find(auth.getJti())
				.filter(session -> session.getUserId().equals(auth.getUserId()) && session.getExpiresAt() > now)
				.orElseThrow(() -> new BusinessException(AuthErrorCode.STEP_UP_EXPIRED));
	}

	/**
	 * 이용 가능하고(잠금 400 ACCOUNT_LOCKED·정지 400 ACCOUNT_SUSPENDED 등은 남은 토큰으로도 막는다) 인증번호로 확인하는 계정(MESSAGE)만.
	 * TOTP 등은 400 UNSUPPORTED_LOGIN_TYPE(생체 로그인 대상이 아니다)
	 */
	private User messageUser(AuthUser auth) {
		User user = accountLock.requireUsable(auth.getUserId());
		if (!user.usesMessageLogin()) {
			throw new BusinessException(AuthErrorCode.UNSUPPORTED_LOGIN_TYPE);
		}
		return user;
	}

	/**
	 * 2단계 인증(OTP·생체)을 마친 뒤(토큰의 auth_time) recent-auth 시간 안인지. 비밀번호 변경으로 재발급된 토큰은 이전 값을 이어받으므로
	 * 비밀번호(지식 요소)만으로 창이 다시 열리지 않는다. auth_time 이 없는 배포 전 토큰은 recent 가 아니다(본인 확인 필요)
	 */
	private boolean isRecentlyAuthenticated(AuthUser auth) {
		Instant authTime = auth.getAuthTime();
		return authTime != null && !clock.instant().isAfter(authTime.plusSeconds(bioProps.getRecentAuthSeconds()));
	}

	private long nowSeconds() {
		return clock.instant().getEpochSecond();
	}
}
