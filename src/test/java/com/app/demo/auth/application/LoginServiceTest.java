package com.app.demo.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.app.demo.auth.config.AuthProperties;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.exception.ErrorCode;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.DeviceState;
import com.app.demo.user.domain.PasswordChangeReason;
import com.app.demo.user.domain.PasswordHash;
import com.app.demo.user.domain.UseType;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 로그인 1단계 분기: 무결성 → id/pw → 잠금 → 이용 가능 → 신뢰 기기(OTP 생략) → 비밀번호 변경 필요 → 완료. */
class LoginServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String PASSWORD = "Right1234!";
	private static final String DEVICE_ID = "device-1";
	private static final String DEVICE_SECRET = "device-secret";

	private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final LocalDateTime now = LocalDateTime.now(clock);
	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final ChallengeService challenges = mock(ChallengeService.class);
	private final LoginCompletion completion = mock(LoginCompletion.class);
	private final DeviceIntegrityService integrity = mock(DeviceIntegrityService.class);
	private final AccountLockService accountLock =
			new AccountLockService(users, infos, mock(SessionService.class), authProps, clock);
	private final LoginService service = new LoginService(users, infos, accountLock, challenges, completion,
			new PasswordChangePolicy(authProps, clock), integrity);

	@BeforeEach
	void setUp() {
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(challenges.issueMfa(any(), any())).willReturn("mfa-token");
		given(infos.find(USER_ID)).willReturn(Optional.empty());
	}

	@Test
	@DisplayName("무결성 차단(ENFORCE)은 아이디·비밀번호를 보기 전에 400 DEVICE_INSECURE")
	void integrityRejectedBeforeCredentials() {
		willThrow(new BusinessException(AuthErrorCode.DEVICE_INSECURE)).given(integrity).check(any(), any());

		assertError(() -> service.login(command(null)), AuthErrorCode.DEVICE_INSECURE);
		verifyNoInteractions(users);
	}

	@Test
	@DisplayName("없는 아이디·틀린 비밀번호는 같은 401 INVALID_CREDENTIALS")
	void unknownUserAndWrongPasswordLookSame() {
		given(users.findById(USER_ID)).willReturn(Optional.empty());
		assertError(() -> service.login(command(null)), AuthErrorCode.INVALID_CREDENTIALS);

		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(users.failCount(USER_ID)).willReturn(1);
		assertError(() -> service.login(command(null, "Wrong1234!")), AuthErrorCode.INVALID_CREDENTIALS);
	}

	@Test
	@DisplayName("잠긴 계정은 비밀번호와 관계없이 400 ACCOUNT_LOCKED")
	void lockedAccount() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(false);

		assertError(() -> service.login(command(null)), AuthErrorCode.ACCOUNT_LOCKED);
	}

	@Test
	@DisplayName("정지 계정은 비밀번호가 맞으면 400 ACCOUNT_SUSPENDED")
	void suspendedAccount() {
		given(users.findById(USER_ID)).willReturn(Optional.of(baseUser(1).useType(UseType.SUSPENDED).create()));

		assertError(() -> service.login(command(null)), AuthErrorCode.ACCOUNT_SUSPENDED);
	}

	@Test
	@DisplayName("비밀키가 없거나 틀리면 200 MFA_REQUIRED + OTP 챌린지")
	void untrustedDeviceNeedsOtp() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(registeredInfo());

		LoginStep step = service.login(command("wrong-secret"));

		assertThat(step).isInstanceOfSatisfying(LoginStep.MfaRequired.class, mfa -> {
			assertThat(mfa.challenge().getChallengeToken()).isEqualTo("mfa-token");
			assertThat(mfa.challenge().getDeviceState()).isEqualTo(DeviceState.MATCH);
		});
		verify(completion, never()).complete(any(), anyInt(), any(), any());
	}

	@Test
	@DisplayName("TOTP 계정은 신뢰 기기여도 항상 OTP")
	void totpAlwaysNeedsOtp() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(0, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(registeredInfo());

		assertThat(service.login(command(DEVICE_SECRET))).isInstanceOf(LoginStep.MfaRequired.class);
	}

	@Test
	@DisplayName("신뢰 기기 + 정상 비밀번호면 OTP 없이 로그인 완료")
	void trustedDeviceCompletes() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(registeredInfo());
		LoginStep.Completed completed = new LoginStep.Completed(SessionResult.with().userId(USER_ID).create(), "access");
		given(completion.complete(any(), eq(1), any(), eq(DeviceState.MATCH))).willReturn(completed);

		assertThat(service.login(command(DEVICE_SECRET))).isSameAs(completed);
	}

	@Test
	@DisplayName("신뢰 기기라도 임시비밀번호·만료 비밀번호면 200 PASSWORD_CHANGE_REQUIRED (토큰 발급 안 함)")
	void passwordChangeRequired() {
		given(infos.findOrCreate(USER_ID)).willReturn(registeredInfo());
		given(challenges.issuePasswordChange(any(), any(), any())).willAnswer(inv -> PasswordChangeChallenge.with()
				.userId(USER_ID).challengeToken("pwc-token").reason(inv.getArgument(2)).create());

		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, true, now.minusDays(1))));
		assertReason(service.login(command(DEVICE_SECRET)), PasswordChangeReason.TEMP_PASSWORD);

		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(91))));
		assertReason(service.login(command(DEVICE_SECRET)), PasswordChangeReason.PASSWORD_EXPIRED);

		verify(completion, never()).complete(any(), anyInt(), any(), any());
	}

	private static void assertReason(LoginStep step, PasswordChangeReason reason) {
		assertThat(step).isInstanceOfSatisfying(LoginStep.PasswordChangeRequired.class,
				change -> assertThat(change.challenge().getReason()).isEqualTo(reason));
	}

	private LoginCommand command(String deviceSecret) {
		return command(deviceSecret, PASSWORD);
	}

	private LoginCommand command(String deviceSecret, String password) {
		return LoginCommand.with()
				.userId(USER_ID)
				.password(password)
				.device(DeviceInfo.of(DEVICE_ID, "ANDROID", "14", "probe", "1.0.0"))
				.deviceSecret(deviceSecret)
				.create();
	}

	private static UserInfo registeredInfo() {
		return UserInfo.with().userId(USER_ID).deviceId(DEVICE_ID).deviceSecretHash(Sha256.hex(DEVICE_SECRET)).create();
	}

	private static User.UserBuilder baseUser(int loginType) {
		return User.with()
				.userId(USER_ID)
				.password(PasswordHash.of(PASSWORD))
				.loginTypeCode(loginType)
				.userType(1)
				.phoneNumber("01000000000")
				.oldPasswords(List.of())
				.useType(UseType.ACTIVE);
	}

	private static User user(int loginType, boolean tempPassword, LocalDateTime lastChangePw) {
		return baseUser(loginType).tempPassword(tempPassword).lastChangePw(lastChangePw).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
