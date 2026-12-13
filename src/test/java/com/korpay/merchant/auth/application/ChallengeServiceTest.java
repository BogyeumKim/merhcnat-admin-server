package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.ChallengeClaims;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 챌린지 단계(otp/send·otp/verify → loadMfa, password/temp → loadPasswordChange)도 로그인과 같은 이용 가능 규칙을 적용한다.
 * 업무 역할이 없는 계정(user_type 10·미정의·NULL)은 챌린지가 유효해도 400 LOGIN_NOT_ALLOWED.
 */
class ChallengeServiceTest {

	private static final String USER_ID = "zz_no_role";
	private static final String TOKEN = "challenge-token";

	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final TokenProvider tokens = mock(TokenProvider.class);
	private final Clock clock = Clock.system(ZoneId.of("Asia/Seoul"));
	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final AccountLockService accountLock = new AccountLockService(users, infos, mock(SessionService.class), authProps, clock);
	private final ChallengeService challenges = new ChallengeService(users, infos, tokens,
			new OtpProperties(6, 300, 900, 180, 60, 5, "test-hash-secret", null), authProps, accountLock, clock);

	@Test
	@DisplayName("역할 없는 계정은 OTP 챌린지·비밀번호 변경 챌린지 모두 400 LOGIN_NOT_ALLOWED")
	void challengeRejectsUserWithoutRole() {
		ChallengeClaims claims = ChallengeClaims.with()
				.userId(USER_ID)
				.jti("jti-1")
				.device(DeviceInfo.of("device-1", "ANDROID", null, null, null))
				.expiresAt(LocalDateTime.now(clock).plusMinutes(5))
				.create();
		given(tokens.parseMfaToken(TOKEN)).willReturn(Optional.of(claims));
		given(tokens.parsePasswordChangeToken(TOKEN)).willReturn(Optional.of(claims));
		given(users.findById(USER_ID)).willReturn(Optional.of(User.with()
				.userId(USER_ID)
				.oldPasswords(List.of())
				.useType(UseType.ACTIVE)
				.userType(10)
				.passwordFailCount(0)
				.create()));

		assertLoginNotAllowed(() -> challenges.loadMfa(TOKEN));
		assertLoginNotAllowed(() -> challenges.loadPasswordChange(TOKEN));
	}

	private static void assertLoginNotAllowed(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.LOGIN_NOT_ALLOWED));
	}
}
