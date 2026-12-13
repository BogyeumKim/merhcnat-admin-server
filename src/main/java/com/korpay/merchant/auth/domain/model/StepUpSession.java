package com.korpay.merchant.auth.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** 진행 중인 본인 확인(step-up). 로그인 세션(Access-Token jti)에 묶어 Redis 에만 저장한다(JSON). 시각은 epoch 초. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create", toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StepUpSession {

	/** 시작한 사용자(다른 사용자의 jti 로는 쓸 수 없다) */
	private final String userId;

	/** 시작 시각. 연장해도 시작 + 절대 상한(otp.challenge-max-seconds)을 넘지 않는다 */
	private final long startedAt;

	/** 본인 확인을 끝내야 하는 시각(발송 때마다 OTP 만료 + 60초까지 연장) */
	private final long expiresAt;

	/** 발송한 인증번호의 HMAC 해시(아직 발송 전이면 null). 새로 발송하면 이전 번호는 폐기된다 */
	private final @Nullable String otpHash;

	/** 인증번호 만료 시각(발송 전이면 0) */
	private final long otpExpiresAt;

	/** 새 인증번호를 담고 유효 시각을 바꾼 세션 */
	public StepUpSession withOtp(String hash, long otpExpiry, long sessionExpiry) {
		return toBuilder().expiresAt(sessionExpiry).otpHash(hash).otpExpiresAt(otpExpiry).create();
	}
}
