package com.korpay.merchant.auth.application;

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

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.BiometricTestKeys;
import com.korpay.merchant.auth.infrastructure.redis.BiometricChallengeStore;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.DeviceState;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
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

/** 로그인 1단계: 무결성 → id/pw → 잠금 → 이용 가능 → 항상 MFA_REQUIRED(생체 키가 등록된 신뢰 기기면 biometric 챌린지 추가). */
class LoginServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String PASSWORD = "Right1234!";
	private static final String DEVICE_ID = "device-1";
	private static final String DEVICE_SECRET = "device-secret";
	private static final String MFA_JTI = "mfa-jti";
	private static final String BIO_PUBLIC_KEY = "registered-bio-key";
	private static final String BIO_KEY_ID = "4f1a2b3c" + "0".repeat(56);

	private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final LocalDateTime now = LocalDateTime.now(clock);
	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final ChallengeService challenges = mock(ChallengeService.class);
	private final DeviceIntegrityService integrity = mock(DeviceIntegrityService.class);
	private final BiometricChallengeStore biometricStore = InMemoryBiometricChallengeStore.create();
	private final BiometricChallengeService biometricChallenges =
			new BiometricChallengeService(biometricStore, BiometricTestKeys.PROPS, clock);
	private final AccountLockService accountLock =
			new AccountLockService(users, infos, mock(SessionService.class), authProps, clock);
	private final LoginService service = new LoginService(users, infos, accountLock, challenges, biometricChallenges, integrity);

	@BeforeEach
	void setUp() {
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(challenges.issueMfa(any(), any())).willReturn(new ChallengeService.IssuedMfa("mfa-token", MFA_JTI));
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
	@DisplayName("비밀키가 없거나 틀리면 200 MFA_REQUIRED + OTP 챌린지(생체 챌린지 없음)")
	void untrustedDeviceNeedsOtp() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(enrolledInfo());

		LoginStep step = service.login(command("wrong-secret"));

		assertThat(step).isInstanceOfSatisfying(LoginStep.MfaRequired.class, mfa -> {
			assertThat(mfa.getChallenge().getChallengeToken()).isEqualTo("mfa-token");
			assertThat(mfa.getChallenge().getDeviceState()).isEqualTo(DeviceState.MATCH);
			assertThat(mfa.getChallenge().getBiometric()).isNull();
		});
	}

	@Test
	@DisplayName("이 기기가 다른 계정 소유면 CHANGED + 다른 계정 표시만, 그 계정 아이디는 마스킹해도 내려주지 않는다")
	void deviceOwnedByOtherAccountHidesOwnerId() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(UserInfo.with().userId(USER_ID).create());
		given(infos.findUserIdByDeviceId(DEVICE_ID)).willReturn("other_owner");

		assertThat(service.login(command(null))).isInstanceOfSatisfying(LoginStep.MfaRequired.class, mfa -> {
			assertThat(mfa.getChallenge().getDeviceState()).isEqualTo(DeviceState.CHANGED);
			assertThat(mfa.getChallenge().getDeviceRegisteredToOtherAccount()).isTrue();
			assertThat(mfa.getChallenge().getRegisteredUserIdMasked()).isNull();
		});
	}

	@Test
	@DisplayName("본인의 다른 기기가 등록돼 있으면 CHANGED + 본인 아이디(마스킹)")
	void ownOtherDeviceShowsOwnMaskedId() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(UserInfo.with().userId(USER_ID).deviceId("old-device").create());

		assertThat(service.login(command(null))).isInstanceOfSatisfying(LoginStep.MfaRequired.class, mfa -> {
			assertThat(mfa.getChallenge().getDeviceState()).isEqualTo(DeviceState.CHANGED);
			assertThat(mfa.getChallenge().getDeviceRegisteredToOtherAccount()).isNull();
			assertThat(mfa.getChallenge().getRegisteredUserIdMasked()).isEqualTo("uni****er");
		});
	}

	@Test
	@DisplayName("등록 기기 + 비밀키가 맞아도 OTP 를 생략하지 않는다(생체 키가 없으면 MFA_REQUIRED, 생체 챌린지 없음)")
	void trustedDeviceStillNeedsSecondFactor() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(registeredInfo().create());

		assertThat(service.login(command(DEVICE_SECRET))).isInstanceOfSatisfying(LoginStep.MfaRequired.class,
				mfa -> assertThat(mfa.getChallenge().getBiometric()).isNull());
	}

	@Test
	@DisplayName("MESSAGE + 비밀키 일치 + 생체 키 등록이면 MFA_REQUIRED 에 이 시도(MFA jti)·사용자·기기에 묶인 생체 챌린지를 싣는다")
	void enrolledTrustedDeviceGetsBiometricChallenge() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(enrolledInfo());

		LoginStep step = service.login(command(DEVICE_SECRET));

		assertThat(step).isInstanceOfSatisfying(LoginStep.MfaRequired.class, mfa -> {
			BiometricChallengeResult biometric = mfa.getChallenge().getBiometric();
			assertThat(biometric).isNotNull();
			assertThat(biometric.getClaims().getPurpose()).isEqualTo("LOGIN");
			assertThat(biometric.getClaims().getDih()).isEqualTo(Sha256.hex(DEVICE_ID));
			assertThat(biometric.getKeyId()).isEqualTo(BIO_KEY_ID.substring(0, 8)); // 앱이 서명 전에 자기 키와 비교
			assertThat(biometricStore.consume(biometric.getChallengeId())).hasValueSatisfying(stored -> {
				assertThat(stored.getUserId()).isEqualTo(USER_ID);
				assertThat(stored.getSessionJti()).isEqualTo(MFA_JTI);
			});
		});
	}

	@Test
	@DisplayName("TOTP 계정은 신뢰 기기·생체 키가 있어도 항상 OTP(생체 챌린지 없음)")
	void totpAlwaysNeedsOtp() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(0, false, now.minusDays(1))));
		given(infos.findOrCreate(USER_ID)).willReturn(enrolledInfo());

		assertThat(service.login(command(DEVICE_SECRET))).isInstanceOfSatisfying(LoginStep.MfaRequired.class,
				mfa -> assertThat(mfa.getChallenge().getBiometric()).isNull());
	}

	@Test
	@DisplayName("임시·만료 비밀번호도 1단계는 MFA_REQUIRED(비밀번호 변경 안내는 2단계 인증 뒤)")
	void passwordChangeAfterSecondFactor() {
		given(infos.findOrCreate(USER_ID)).willReturn(enrolledInfo());

		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, true, now.minusDays(1))));
		assertThat(service.login(command(DEVICE_SECRET))).isInstanceOf(LoginStep.MfaRequired.class);

		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, false, now.minusDays(91))));
		assertThat(service.login(command(DEVICE_SECRET))).isInstanceOf(LoginStep.MfaRequired.class);
		verify(challenges, never()).issuePasswordChange(any(), any(), any());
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

	private static UserInfo.UserInfoBuilder registeredInfo() {
		return UserInfo.with().userId(USER_ID).deviceId(DEVICE_ID).deviceSecretHash(Sha256.hex(DEVICE_SECRET));
	}

	private static UserInfo enrolledInfo() {
		return registeredInfo().bioPublicKey(BIO_PUBLIC_KEY).bioKeyId(BIO_KEY_ID).create();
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
