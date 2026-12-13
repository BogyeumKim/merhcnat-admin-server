package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.ChallengeClaims;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/** OTP 발송·검증 테스트가 함께 쓰는 사용자·챌린지 값 */
final class OtpServiceFixture {

	static final String USER_ID = "unit_user";
	static final String JTI = "jti-1";
	static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	static final LocalDateTime NOW = LocalDateTime.now(CLOCK);

	private OtpServiceFixture() {
	}

	/** loginType: 0 TOTP / 1 MESSAGE. 휴대폰 번호만 있다 */
	static User user(int loginType, boolean tempPassword) {
		return User.with()
				.userId(USER_ID)
				.password(PasswordHash.of("Right1234!"))
				.loginTypeCode(loginType)
				.userType(1)
				.phoneNumber("01000000000")
				.totpSecret("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
				.oldPasswords(List.of())
				.useType(UseType.ACTIVE)
				.tempPassword(tempPassword)
				.lastChangePw(NOW.minusDays(1))
				.create();
	}

	static Challenge challenge(User user, UserInfo info) {
		ChallengeClaims claims = ChallengeClaims.with()
				.userId(USER_ID)
				.jti(JTI)
				.device(DeviceInfo.of("device-1", "ANDROID", null, null, null))
				.expiresAt(NOW.plusMinutes(15))
				.create();
		return Challenge.with().claims(claims).user(user).info(info).create();
	}

	static UserInfo.UserInfoBuilder info() {
		return UserInfo.with().userId(USER_ID).mfaJti(JTI).mfaExpiresAt(NOW.plusMinutes(5));
	}
}
