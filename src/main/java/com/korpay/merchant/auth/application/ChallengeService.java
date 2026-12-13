package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.ChallengeClaims;
import com.korpay.merchant.auth.support.IdMasking;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.logging.RequestLogContext;
import com.korpay.merchant.support.security.AuthAuditContext;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordChangeReason;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 일회용 챌린지 토큰(서명된 JWT + user_info.mfa_jti) 발급·검증·소진.
 * 새로 발급하면 jti 가 바뀌어 이전 토큰은 자동 무효화된다(사용자당 최신 1개만 유효).
 * <ul>
 *   <li>MFA 챌린지: id/pw 통과 후 2단계 인증(OTP 또는 생체)에서 사용. 기본 5분이고 OTP 를 발송할 때마다 연장되며(user_info.mfa_expires_at),
 *       토큰 자체의 만료(로그인 시점 + 15분)가 절대 상한이다.</li>
 *   <li>비밀번호 변경 챌린지: 임시·만료 비밀번호를 바꿀 때 사용. 고정 시간(auth.password-change-challenge-seconds).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
class ChallengeService {

	private final UserRepository users;
	private final UserInfoRepository infos;
	private final TokenProvider tokens;
	private final OtpProperties otpProps;
	private final AuthProperties authProps;
	private final AccountLockService accountLock;
	private final Clock clock;

	/** MFA 챌린지 발급. jti 는 같은 로그인 시도에 묶을 값(생체 챌린지 등)에 쓴다 */
	IssuedMfa issueMfa(String userId, DeviceInfo device) {
		String jti = newJti(userId, otpProps.getChallengeTtlSeconds());
		String token = tokens.createMfaToken(userId, jti, device, otpProps.getChallengeMaxSeconds());
		return new IssuedMfa(token, jti);
	}

	PasswordChangeChallenge issuePasswordChange(String userId, DeviceInfo device, PasswordChangeReason reason) {
		long ttlSeconds = authProps.getPasswordChangeChallengeSeconds();
		String jti = newJti(userId, ttlSeconds);
		String token = tokens.createPasswordChangeToken(userId, jti, device, ttlSeconds);
		return PasswordChangeChallenge.with()
				.userId(userId)
				.challengeToken(token)
				.reason(reason)
				.create();
	}

	Challenge loadMfa(String token) {
		Optional<ChallengeClaims> parsed = tokens.parseMfaToken(token);
		return load(parsed);
	}

	Challenge loadPasswordChange(String token) {
		Optional<ChallengeClaims> parsed = tokens.parsePasswordChangeToken(token);
		return load(parsed);
	}

	/** 현재 jti 와 일치할 때만 소진한다. 동시 요청으로 같은 토큰을 두 번 쓰면 뒤 요청은 만료 처리된다. */
	void consume(Challenge challenge) {
		if (!infos.consumeMfa(challenge.getUser().getUserId(), challenge.getClaims().getJti())) {
			throw expired();
		}
	}

	/**
	 * 새 jti 와 유효 시각(now + ttl)을 저장해 이전에 발급한 토큰을 무효화한다.
	 * user_info 행은 로그인 1단계에서 이미 만들어졌다(LoginService 가 findOrCreate).
	 */
	private String newJti(String userId, long ttlSeconds) {
		String jti = UUID.randomUUID().toString();
		LocalDateTime expiresAt = LocalDateTime.now(clock).plusSeconds(ttlSeconds);
		infos.issueChallenge(userId, jti, expiresAt);
		AuthAuditContext.loginAttempt(jti); // 감사 로그의 로그인 시도 ID(jti 해시 앞자리)
		return jti;
	}

	/** 서명/만료 → 사용자 존재 → 잠금 → 이용 가능 → 최신 jti·유효 시각. 잠금/정지 외에는 모두 만료로 처리한다. */
	private Challenge load(Optional<ChallengeClaims> parsed) {
		ChallengeClaims claims = parsed.orElseThrow(ChallengeService::expired);
		String maskedUserId = IdMasking.mask(claims.getUserId());
		String deviceIdHash = Sha256.hex(claims.getDevice().getDeviceId());
		AuthAuditContext.subject(maskedUserId, deviceIdHash);
		RequestLogContext.loginUser(claims.getUserId());
		AuthAuditContext.loginAttempt(claims.getJti());
		User user = users.findById(claims.getUserId()).orElseThrow(ChallengeService::expired);
		accountLock.checkLocked(user);
		accountLock.checkUsable(user);
		UserInfo info = infos.find(user.getUserId()).orElseThrow(ChallengeService::expired);
		if (!info.isCurrentChallenge(claims.getJti(), LocalDateTime.now(clock))) {
			throw expired(); // 이미 사용했거나, 더 새로운 로그인이 발급됐거나, 유효 시각이 지남
		}
		return Challenge.with()
				.claims(claims)
				.user(user)
				.info(info)
				.create();
	}

	/** 서명 오류·만료·소진·더 새로운 로그인 발급 등은 모두 "처음부터 다시 로그인" 으로 안내한다. */
	private static BusinessException expired() {
		return new BusinessException(AuthErrorCode.CHALLENGE_EXPIRED);
	}

	/** 발급한 MFA 챌린지 토큰과 그 jti */
	@Getter
	@AllArgsConstructor
	static final class IssuedMfa {
		private final String token;
		private final String jti;
	}
}
