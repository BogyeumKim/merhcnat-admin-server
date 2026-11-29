package com.app.demo.auth.application;

import com.app.demo.auth.config.OtpProperties;
import com.app.demo.auth.domain.ContactMasking;
import com.app.demo.auth.domain.OtpChannel;
import com.app.demo.auth.domain.OtpHasher;
import com.app.demo.auth.domain.OtpSender;
import com.app.demo.auth.domain.policy.OtpChannelPolicy;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.exception.ErrorCode;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 로그인 2단계 – OTP 발송(카카오/SMS/이메일). 비밀번호 대신 1단계의 챌린지 토큰으로 진행한다.
 * 사용자당 유효 OTP 는 1개라 새로 보내면 이전 코드는 자동 폐기된다. 남용 방지는 챌린지당 발송 횟수(수단 합산) 상한 하나로 한다.
 * resendAfterSeconds 는 앱 화면 타이머용 힌트일 뿐 서버는 막지 않는다.
 */
@Service
@RequiredArgsConstructor
public class OtpSendService {

	private static final SecureRandom RANDOM = new SecureRandom();
	/** OTP 만료 후에도 챌린지를 이만큼 더 유지해 입력 도중 만료되지 않게 한다 */
	private static final long CHALLENGE_GRACE_SECONDS = 60;

	private final UserInfoRepository infos;
	private final OtpSender sender;
	private final OtpHasher hasher;
	private final OtpProperties otpProps;
	private final ChallengeService challenges;
	private final Clock clock;

	public OtpSentResult sendOtp(OtpSendCommand cmd) {
		// ── [1단계] 챌린지: 서명·만료 → 잠금·이용 가능 → 최신 jti ──
		Challenge ch = challenges.loadMfa(cmd.getChallengeToken());
		User user = ch.getUser();

		// ── [2단계] 수단: 로그인 유형 → 쓸 수 있는 수단 → 발송 가능 → 수신처 ──
		Optional<ErrorCode> channelRejection = OtpChannelPolicy.checkSendable(user, cmd.getChannel());
		if (channelRejection.isPresent()) {
			throw new BusinessException(channelRejection.orElseThrow());
		}
		OtpChannel channel = Objects.requireNonNull(cmd.getChannel()); // 정책이 null(알 수 없는 값)을 거절했다
		String destination = channel.contactOf(user).orElseThrow(() -> new BusinessException(AuthErrorCode.OTP_CHANNEL_INVALID));

		// ── [3단계] 발송: 횟수 예약 → 해시 저장 → 발송 ──
		LocalDateTime now = LocalDateTime.now(clock);
		int remainingSends = reserveSend(ch, now);
		String code = generateCode();
		String codeHash = hasher.hash(user.getUserId(), code); // 평문은 저장하지 않고 해시만 저장
		LocalDateTime expiresAt = now.plusSeconds(otpProps.ttlSeconds());
		infos.saveOtp(user.getUserId(), codeHash, channel.name(), expiresAt, now);
		sender.send(channel, destination, code);
		String maskedDestination = ContactMasking.mask(channel, destination);
		return sentResult(channel, remainingSends, maskedDestination);
	}

	/**
	 * 발송 1회를 원자적으로 예약한다(챌린지당 상한 + 챌린지 일치를 UPDATE 한 문장으로 확인).
	 * 동시에 여러 번 요청해도 상한을 넘겨 발송되지 않는다. 예약에 실패하면 어떤 규칙에 걸렸는지 다시 읽어 알려 준다.
	 * 예약과 함께 챌린지 유효 시각을 연장한다.
	 *
	 * @return 이 챌린지에서 남은 발송 횟수
	 */
	private int reserveSend(Challenge ch, LocalDateTime now) {
		String userId = ch.getUser().getUserId();
		LocalDateTime challengeExpiry = extendedChallengeExpiry(ch, now);
		boolean reserved = infos.reserveOtpSend(userId, ch.getClaims().getJti(), otpProps.maxSendsPerChallenge(), challengeExpiry);
		UserInfo after = infos.find(userId).orElseThrow(() -> new BusinessException(AuthErrorCode.CHALLENGE_EXPIRED));
		if (!reserved) {
			throw sendRejection(after);
		}
		return after.remainingChallengeSends(otpProps.maxSendsPerChallenge());
	}

	/**
	 * 새 OTP 를 입력할 시간을 보장하도록 (OTP 만료 + 60초)까지 연장한다. 지금 남은 시간보다 줄이지는 않고,
	 * 토큰의 절대 상한(로그인 + 15분)은 넘지 않는다.
	 */
	private LocalDateTime extendedChallengeExpiry(Challenge ch, LocalDateTime now) {
		LocalDateTime wanted = now.plusSeconds(otpProps.ttlSeconds() + CHALLENGE_GRACE_SECONDS);
		LocalDateTime current = ch.getInfo().getMfaExpiresAt();
		if (current != null && current.isAfter(wanted)) {
			wanted = current;
		}
		LocalDateTime cap = ch.getClaims().getExpiresAt();
		return wanted.isBefore(cap) ? wanted : cap;
	}

	/** 예약 실패 사유: 챌린지당 상한(400 OTP_SEND_LIMIT_EXCEEDED, data 없음) → 그 외는 챌린지가 바뀐 경우(401) */
	private BusinessException sendRejection(UserInfo info) {
		if (info.hasReachedChallengeSendLimit(otpProps.maxSendsPerChallenge())) {
			return new BusinessException(AuthErrorCode.OTP_SEND_LIMIT_EXCEEDED);
		}
		return new BusinessException(AuthErrorCode.CHALLENGE_EXPIRED);
	}

	/** [전환 기간] 휴대폰 수단이면 maskedPhone 도 같은 값으로 내려준다. */
	private OtpSentResult sentResult(OtpChannel channel, int remainingSends, String maskedDestination) {
		String maskedPhone = channel.usesPhone() ? maskedDestination : null;
		return OtpSentResult.with()
				.expiresInSeconds(otpProps.ttlSeconds())
				.resendAfterSeconds(otpProps.resendHintSeconds())
				.remainingSends(remainingSends)
				.maskedDestination(maskedDestination)
				.maskedPhone(maskedPhone)
				.create();
	}

	/** 암호학적으로 안전한 난수로 OTP 숫자열 생성. [개발용] 고정 OTP 가 설정되어 있으면 그 값을 쓴다. */
	private String generateCode() {
		String fixed = otpProps.devFixedCode();
		if (otpProps.hasDevFixedCode() && fixed != null) {
			return fixed;
		}
		StringBuilder sb = new StringBuilder(otpProps.length());
		for (int i = 0; i < otpProps.length(); i++) {
			sb.append(RANDOM.nextInt(10));
		}
		return sb.toString();
	}
}
