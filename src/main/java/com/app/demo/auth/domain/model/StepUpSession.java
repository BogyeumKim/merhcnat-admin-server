package com.app.demo.auth.domain.model;

import org.jspecify.annotations.Nullable;

/**
 * 진행 중인 본인 확인(step-up). 로그인 세션(Access-Token jti)에 묶어 Redis 에만 저장한다. 시각은 epoch 초.
 *
 * @param userId       시작한 사용자(다른 사용자의 jti 로는 쓸 수 없다)
 * @param startedAt    시작 시각. 연장해도 시작 + 절대 상한(otp.challenge-max-seconds)을 넘지 않는다
 * @param expiresAt    본인 확인을 끝내야 하는 시각(발송 때마다 OTP 만료 + 60초까지 연장)
 * @param otpHash      발송한 인증번호의 HMAC 해시(아직 발송 전이면 null). 새로 발송하면 이전 번호는 폐기된다
 * @param otpExpiresAt 인증번호 만료 시각(발송 전이면 0)
 */
public record StepUpSession(
		String userId,
		long startedAt,
		long expiresAt,
		@Nullable String otpHash,
		long otpExpiresAt) {

	/** 새 인증번호를 담고 유효 시각을 바꾼 세션 */
	public StepUpSession withOtp(String hash, long otpExpiry, long sessionExpiry) {
		return new StepUpSession(userId, startedAt, sessionExpiry, hash, otpExpiry);
	}
}
