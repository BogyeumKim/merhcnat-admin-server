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
import com.app.demo.auth.domain.BiometricPurpose;
import com.app.demo.auth.domain.BiometricTestKeys;
import com.app.demo.auth.infrastructure.NimbusBiometricSignatureVerifier;
import com.app.demo.auth.exception.AuthErrorCode;
import com.app.demo.global.exception.BusinessException;
import com.app.demo.global.exception.ErrorCode;
import com.app.demo.global.security.Sha256;
import com.app.demo.user.domain.DeviceInfo;
import com.app.demo.user.domain.DeviceState;
import com.app.demo.user.domain.PasswordChangeReason;
import com.app.demo.user.domain.UseType;
import com.app.demo.user.domain.User;
import com.app.demo.user.domain.UserInfo;
import com.app.demo.user.domain.UserInfoRepository;
import com.app.demo.user.domain.UserRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import java.security.KeyPair;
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

/**
 * 생체 로그인: 무결성 → 챌린지(일회용·LOGIN·같은 기기) → 기기 소유 계정 + 기기 비밀키 → 잠금·이용 가능·MESSAGE → 서명 → 비밀번호 변경 필요 → 완료.
 * 기기 비밀키가 맞기 전 실패는 횟수 불변, 맞은 뒤 서명 실패만 비밀번호와 같은 횟수에 합산한다.
 */
class BiometricLoginServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String DEVICE_ID = "device-1";
	private static final String DEVICE_SECRET = "device-secret";
	private static final DeviceInfo DEVICE = DeviceInfo.of(DEVICE_ID, "ANDROID", null, null, null);

	private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final LocalDateTime now = LocalDateTime.now(clock);
	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final SessionService sessions = mock(SessionService.class);
	private final ChallengeService passwordChallenges = mock(ChallengeService.class);
	private final LoginCompletion completion = mock(LoginCompletion.class);
	private final DeviceIntegrityService integrity = mock(DeviceIntegrityService.class);
	private final BiometricChallengeService challenges =
			new BiometricChallengeService(new InMemoryBiometricChallengeStore(), BiometricTestKeys.PROPS, clock);
	private final AccountLockService accountLock = new AccountLockService(users, infos, sessions, authProps, clock);
	private final BiometricLoginService service = new BiometricLoginService(users, infos, accountLock, challenges,
			new NimbusBiometricSignatureVerifier(BiometricTestKeys.PROPS, clock), passwordChallenges, completion, new PasswordChangePolicy(authProps, clock), integrity, clock);

	private final KeyPair pair = BiometricTestKeys.p256();
	private final LoginStep.Completed completed = new LoginStep.Completed(SessionResult.with().userId(USER_ID).create(), "access");

	@BeforeEach
	void setUp() {
		given(infos.findUserIdByDeviceId(DEVICE_ID)).willReturn(USER_ID);
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, 0, now.minusDays(1))));
		given(infos.find(USER_ID)).willReturn(Optional.of(enrolledInfo()));
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(completion.complete(any(), anyInt(), any(), any())).willReturn(completed);
	}

	@Test
	@DisplayName("등록 키로 서버 클레임을 JWS(ES256) 서명하면 로그인 완료(MATCH), 마지막 사용 시각 기록, 예약한 횟수는 환불")
	void signedChallengeCompletes() {
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);

		LoginStep step = service.login(command(challenge.getChallengeId(), BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()), DEVICE_SECRET));

		assertThat(step).isSameAs(completed);
		verify(completion).complete(any(), eq(1), eq(DEVICE), eq(DeviceState.MATCH));
		verify(infos).markBiometricUsed(USER_ID, now);
		verify(users).refundAttempt(USER_ID);
	}

	@Test
	@DisplayName("챌린지는 한 번만 쓸 수 있다(같은 challengeId 재사용은 401 BIOMETRIC_INVALID)")
	void challengeIsSingleUse() {
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);
		String jws = BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant());
		service.login(command(challenge.getChallengeId(), jws, DEVICE_SECRET));

		assertInvalid(() -> service.login(command(challenge.getChallengeId(), jws, DEVICE_SECRET)));
	}

	@Test
	@DisplayName("다른 기기가 받은 챌린지·등록용 챌린지·없는 챌린지는 401 BIOMETRIC_INVALID, 횟수 불변")
	void foreignChallengeRejected() {
		BiometricChallengeResult otherDevice = service.issueLoginChallenge(DeviceInfo.of("device-2", "ANDROID", null, null, null));
		BiometricChallengeResult enroll = challenges.issue(BiometricPurpose.ENROLL, Sha256.hex(DEVICE_ID), USER_ID, "jti");

		assertInvalid(() -> service.login(command(otherDevice.getChallengeId(), BiometricTestKeys.jws(pair, otherDevice.getClaims(), clock.instant()), DEVICE_SECRET)));
		assertInvalid(() -> service.login(command(enroll.getChallengeId(), BiometricTestKeys.jws(pair, enroll.getClaims(), clock.instant()), DEVICE_SECRET)));
		assertInvalid(() -> service.login(command("missing", "sig", DEVICE_SECRET)));
		verify(users, never()).reserveAttempt(any(), anyInt());
	}

	@Test
	@DisplayName("등록 계정 없는 기기·기기 비밀키 불일치·미등록 키는 모두 같은 401 BIOMETRIC_INVALID, 횟수 불변")
	void failuresBeforeDeviceProofAreUncounted() {
		given(infos.findUserIdByDeviceId(DEVICE_ID)).willReturn(null);
		assertInvalid(() -> loginWithFreshChallenge(DEVICE_SECRET));

		given(infos.findUserIdByDeviceId(DEVICE_ID)).willReturn(USER_ID);
		assertInvalid(() -> loginWithFreshChallenge("wrong-secret"));
		assertInvalid(() -> loginWithFreshChallenge(null));

		given(infos.find(USER_ID)).willReturn(Optional.of(registeredInfo().create()));
		assertInvalid(() -> loginWithFreshChallenge(DEVICE_SECRET));

		verify(users, never()).reserveAttempt(any(), anyInt());
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("기기 비밀키가 맞은 뒤 서명 실패는 401 BIOMETRIC_INVALID 이고 실패 횟수에 합산(예약 후 환불 없음)")
	void signatureFailureCounted() {
		given(users.failCount(USER_ID)).willReturn(1);
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);
		String foreignSignature = BiometricTestKeys.jws(BiometricTestKeys.p256(), challenge.getClaims(), clock.instant());

		assertInvalid(() -> service.login(command(challenge.getChallengeId(), foreignSignature, DEVICE_SECRET)));
		verify(users).reserveAttempt(USER_ID, 5);
		verify(users, never()).refundAttempt(USER_ID);
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("등록 키로 서명했어도 클레임이 챌린지와 다르면(다른 기기 해시) 서명 실패와 같다: 401 BIOMETRIC_INVALID + 횟수 합산")
	void claimMismatchCountedLikeSignatureFailure() {
		given(users.failCount(USER_ID)).willReturn(1);
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);
		String tampered = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256),
				BiometricTestKeys.claimsSet(challenge.getClaims(), clock.instant()).claim("dih", "other-device-hash").build());

		assertInvalid(() -> service.login(command(challenge.getChallengeId(), tampered, DEVICE_SECRET)));
		verify(users).reserveAttempt(USER_ID, 5);
		verify(users, never()).refundAttempt(USER_ID);
	}

	@Test
	@DisplayName("서명 실패로 한도(5회)에 도달하면 그 순간 400 ACCOUNT_LOCKED + 세션 삭제")
	void fifthSignatureFailureLocks() {
		given(users.failCount(USER_ID)).willReturn(5);
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);

		assertError(() -> service.login(command(challenge.getChallengeId(), "AAAA", DEVICE_SECRET)), AuthErrorCode.ACCOUNT_LOCKED);
		verify(infos).markLocked(eq(USER_ID), any());
		verify(sessions).end(USER_ID);
	}

	@Test
	@DisplayName("잠긴 계정은 서명을 비교하지 않고 400 ACCOUNT_LOCKED(맞는 서명이어도)")
	void lockedAccountSkipsSignature() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, 5, now.minusDays(1))));

		assertError(this::loginWithValidSignature, AuthErrorCode.ACCOUNT_LOCKED);
		verify(users, never()).reserveAttempt(any(), anyInt());
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("TOTP 사용자는 생체 로그인 대상이 아니다(401 BIOMETRIC_INVALID)")
	void totpUserRejected() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(0, 0, now.minusDays(1))));

		assertInvalid(this::loginWithValidSignature);
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("만료된 비밀번호면 서명이 맞아도 PASSWORD_CHANGE_REQUIRED(변경 때 현재 비밀번호 필요)")
	void expiredPasswordRequiresChange() {
		given(users.findById(USER_ID)).willReturn(Optional.of(user(1, 0, now.minusDays(91))));
		PasswordChangeChallenge pwc = PasswordChangeChallenge.with().userId(USER_ID).challengeToken("pwc")
				.reason(PasswordChangeReason.PASSWORD_EXPIRED).create();
		given(passwordChallenges.issuePasswordChange(USER_ID, DEVICE, PasswordChangeReason.PASSWORD_EXPIRED)).willReturn(pwc);

		assertThat(loginWithValidSignature()).isInstanceOf(LoginStep.PasswordChangeRequired.class);
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("무결성 차단(ENFORCE)은 챌린지를 소진하기 전에 400 DEVICE_INSECURE")
	void integrityFirst() {
		willThrow(new BusinessException(AuthErrorCode.DEVICE_INSECURE)).given(integrity).check(any(), any());
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);

		assertError(() -> service.login(command(challenge.getChallengeId(), "sig", DEVICE_SECRET)), AuthErrorCode.DEVICE_INSECURE);
		assertThat(challenges.consume(challenge.getChallengeId())).isPresent();
	}

	private LoginStep loginWithValidSignature() {
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);
		return service.login(command(challenge.getChallengeId(), BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()), DEVICE_SECRET));
	}

	private LoginStep loginWithFreshChallenge(String deviceSecret) {
		BiometricChallengeResult challenge = service.issueLoginChallenge(DEVICE);
		return service.login(command(challenge.getChallengeId(), BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()), deviceSecret));
	}

	private static BiometricLoginCommand command(String challengeId, String jws, String deviceSecret) {
		return BiometricLoginCommand.with().challengeId(challengeId).jws(jws).device(DEVICE).deviceSecret(deviceSecret).create();
	}

	private UserInfo enrolledInfo() {
		return registeredInfo().bioPublicKey(BiometricTestKeys.publicKey(pair)).create();
	}

	private static UserInfo.UserInfoBuilder registeredInfo() {
		return UserInfo.with().userId(USER_ID).deviceId(DEVICE_ID).deviceSecretHash(Sha256.hex(DEVICE_SECRET));
	}

	private static User user(int loginType, int failCount, LocalDateTime lastChangePw) {
		return User.with().userId(USER_ID).loginTypeCode(loginType).userType(1).passwordFailCount(failCount)
				.lastChangePw(lastChangePw).oldPasswords(List.of()).useType(UseType.ACTIVE).create();
	}

	private static void assertInvalid(ThrowingCallable call) {
		assertError(call, AuthErrorCode.BIOMETRIC_INVALID);
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
