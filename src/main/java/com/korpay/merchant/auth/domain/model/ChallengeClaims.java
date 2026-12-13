package com.korpay.merchant.auth.domain.model;

import com.korpay.merchant.user.domain.model.DeviceInfo;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 챌린지 토큰(mfa·pwc)에서 꺼낸 진행 중인 로그인 정보 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ChallengeClaims {

	private final String userId;

	private final String jti;

	private final DeviceInfo device;

	/** 토큰 자체의 만료 시각(OTP 챌린지는 절대 상한). 실제 유효 시각은 user_info.mfa_expires_at 으로 관리한다 */
	private final LocalDateTime expiresAt;
}
