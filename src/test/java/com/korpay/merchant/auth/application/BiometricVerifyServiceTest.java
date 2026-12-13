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
import com.korpay.merchant.auth.domain.model.BiometricKey;
import com.korpay.merchant.auth.domain.model.BiometricPurpose;
import com.korpay.merchant.auth.domain.model.BiometricTestKeys;
import com.korpay.merchant.auth.domain.model.ChallengeClaims;
import com.korpay.merchant.auth.infrastructure.biometric.BiometricSignatureVerifier;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.model.DeviceInfo;
import com.korpay.merchant.user.domain.model.PasswordChangeReason;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 로그인 2단계 생체 인증: MFA 챌린지(OTP 와 같은 규칙) → 생체 챌린지(일회용·LOGIN·같은 시도·사용자·기기) → 기기 비밀키 → MESSAGE → 키 등록
 * → 서명(실패는 비밀번호와 같은 횟수에 합산) → MFA 챌린지 소진 → 비밀번호 변경 필요 → 완료.
 */
class BiometricVerifyServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String DEVICE_ID = "device-1";
	private static final String DEVICE_SECRET = "device-secret";
	private static final String MFA_JTI = "mfa-jti";
	private static final String TOKEN = "mfa-token";
	private static final DeviceInfo DEVICE = DeviceInfo.of(DEVICE_ID, "ANDROID", null, null, null);

	private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final LocalDateTime now = LocalDateTime.now(clock);
	private final AuthProperties authProps = new AuthProperties(5, 90, 15, 300);
	private final UserRepository users = mock(UserRepository.class);
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final SessionService sessions = mock(SessionService.class);
	private final ChallengeService challenges = mock(ChallengeService.class);
	private final LoginCompletion completion = mock(LoginCompletion.class);
	private final BiometricChallengeService biometricChallenges =
			new BiometricChallengeService(InMemoryBiometricChallengeStore.create(), BiometricTestKeys.PROPS, clock);
	private final AccountLockService accountLock = new AccountLockService(users, infos, sessions, authProps, clock);
	private final BiometricVerifyService service = new BiometricVerifyService(infos, accountLock, challenges, biometricChallenges,
			new BiometricSignatureVerifier(BiometricTestKeys.PROPS, clock), completion, new PasswordChangePolicy(authProps, clock), clock);

	private final KeyPair pair = BiometricTestKeys.p256();
	private final LoginStep.Completed completed = new LoginStep.Completed(SessionResult.with().userId(USER_ID).create(), "access");

	@BeforeEach
	void setUp() {
		givenChallenge(user(1, 0, now.minusDays(1)), enrolledInfo());
		given(users.reserveAttempt(eq(USER_ID), anyInt())).willReturn(true);
		given(completion.completeVerified(any(), any())).willReturn(completed);
		given(infos.markBiometricUsed(any(), any(), any(), any(), any())).willReturn(true);
	}

	@Test
	@DisplayName("등록 키로 서버 클레임을 서명하면 로그인 완료(MATCH, 기기 비밀키 새로 발급), MFA 챌린지 소진, 마지막 사용 시각 기록, 예약 횟수 환불")
	void signedChallengeCompletes() {
		BiometricChallengeResult challenge = issue(MFA_JTI);

		LoginStep step = service.verify(command(challenge.getChallengeId(), validJws(challenge), DEVICE_SECRET));

		assertThat(step).isSameAs(completed);
		verify(completion).completeVerified(any(), eq(DEVICE)); // OTP 와 같이 기기 비밀키 새로 발급
		verify(challenges).consume(any());
		verify(infos).markBiometricUsed(USER_ID, DEVICE_ID, Sha256.hex(DEVICE_SECRET), keyId(), now);
		verify(users).refundAttempt(USER_ID);
	}

	@Test
	@DisplayName("서명이 맞아도 그 사이 키가 해제·교체·기기 변경됐으면(조건부 UPDATE 0건) 401 BIOMETRIC_INVALID, 횟수 불변·MFA 챌린지 유지(OTP 폴백)")
	void keyRemovedDuringVerifyRejected() {
		given(infos.markBiometricUsed(any(), any(), any(), any(), any())).willReturn(false);

		assertInvalid(() -> verifyFresh(DEVICE_SECRET));
		verify(users).refundAttempt(USER_ID);
		verify(challenges, never()).consume(any());
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("생체 챌린지는 한 번만 쓸 수 있다(같은 challengeId 재사용은 401 BIOMETRIC_INVALID)")
	void challengeIsSingleUse() {
		BiometricChallengeResult challenge = issue(MFA_JTI);
		String jws = validJws(challenge);
		service.verify(command(challenge.getChallengeId(), jws, DEVICE_SECRET));

		assertInvalid(() -> service.verify(command(challenge.getChallengeId(), jws, DEVICE_SECRET)));
	}

	@Test
	@DisplayName("다른 로그인 시도·다른 사용자·다른 기기·등록용 챌린지·없는 챌린지는 401 BIOMETRIC_INVALID, 횟수 불변·MFA 챌린지 유지")
	void foreignChallengeRejected() {
		BiometricChallengeResult otherAttempt = issue("older-jti");
		BiometricChallengeResult otherUser = biometricChallenges.issue(BiometricPurpose.LOGIN, Sha256.hex(DEVICE_ID), "other_user", MFA_JTI, null);
		BiometricChallengeResult otherDevice = biometricChallenges.issue(BiometricPurpose.LOGIN, Sha256.hex("device-2"), USER_ID, MFA_JTI, null);
		BiometricChallengeResult enroll = biometricChallenges.issue(BiometricPurpose.ENROLL, Sha256.hex(DEVICE_ID), USER_ID, MFA_JTI, null);

		for (BiometricChallengeResult foreign : List.of(otherAttempt, otherUser, otherDevice, enroll)) {
			assertInvalid(() -> service.verify(command(foreign.getChallengeId(), validJws(foreign), DEVICE_SECRET)));
		}
		assertInvalid(() -> service.verify(command("missing", "sig", DEVICE_SECRET)));
		verify(users, never()).reserveAttempt(any(), anyInt());
		verify(challenges, never()).consume(any());
	}

	@Test
	@DisplayName("기기 비밀키 불일치·생체 키 미등록·TOTP 사용자는 같은 401 BIOMETRIC_INVALID, 횟수 불변")
	void failuresBeforeSignatureAreUncounted() {
		assertInvalid(() -> verifyFresh("wrong-secret"));

		givenChallenge(user(1, 0, now.minusDays(1)), registeredInfo().create());
		assertInvalid(() -> verifyFresh(DEVICE_SECRET));

		givenChallenge(user(0, 0, now.minusDays(1)), enrolledInfo());
		assertInvalid(() -> verifyFresh(DEVICE_SECRET));

		verify(users, never()).reserveAttempt(any(), anyInt());
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("서명 실패(다른 키)는 401 BIOMETRIC_INVALID 이고 실패 횟수에 합산, 생체 등록은 지우지 않고 MFA 챌린지도 남는다(OTP 폴백)")
	void signatureFailureCountedAndKeepsEnrollment() {
		given(users.failCount(USER_ID)).willReturn(1);
		BiometricChallengeResult challenge = issue(MFA_JTI);
		String foreignSignature = BiometricTestKeys.jws(BiometricTestKeys.p256(), challenge.getClaims(), clock.instant());

		assertInvalid(() -> service.verify(command(challenge.getChallengeId(), foreignSignature, DEVICE_SECRET)));
		verify(users).reserveAttempt(USER_ID, 5);
		verify(users, never()).refundAttempt(USER_ID);
		verify(infos, never()).clearBiometric(any());
		verify(challenges, never()).consume(any());
		verifyNoInteractions(completion);
	}

	@Test
	@DisplayName("등록 키로 서명했어도 클레임이 챌린지와 다르면(다른 기기 해시) 서명 실패와 같다: 401 + 횟수 합산")
	void claimMismatchCountedLikeSignatureFailure() {
		given(users.failCount(USER_ID)).willReturn(1);
		BiometricChallengeResult challenge = issue(MFA_JTI);
		String tampered = BiometricTestKeys.sign(pair, new JWSHeader(JWSAlgorithm.ES256),
				BiometricTestKeys.claimsSet(challenge.getClaims(), clock.instant()).claim("dih", "other-device-hash").build());

		assertInvalid(() -> service.verify(command(challenge.getChallengeId(), tampered, DEVICE_SECRET)));
		verify(users).reserveAttempt(USER_ID, 5);
		verify(users, never()).refundAttempt(USER_ID);
	}

	@Test
	@DisplayName("서명 실패로 한도(5회)에 도달하면 그 순간 400 ACCOUNT_LOCKED + 세션 삭제")
	void fifthSignatureFailureLocks() {
		given(users.failCount(USER_ID)).willReturn(5);
		BiometricChallengeResult challenge = issue(MFA_JTI);

		assertError(() -> service.verify(command(challenge.getChallengeId(), "AAAA", DEVICE_SECRET)), AuthErrorCode.ACCOUNT_LOCKED);
		verify(infos).markLocked(eq(USER_ID), any());
		verify(sessions).end(USER_ID);
	}

	@Test
	@DisplayName("challengeToken 오류(만료·소진·잠금)는 OTP 와 같은 응답이고 생체 챌린지를 소진하지 않는다 — OTP 로 끝난 시도의 생체 인증도 이것으로 거부")
	void challengeTokenErrorsLikeOtp() {
		BiometricChallengeResult challenge = issue(MFA_JTI);
		willThrow(new BusinessException(AuthErrorCode.CHALLENGE_EXPIRED)).given(challenges).loadMfa(TOKEN);

		assertError(() -> service.verify(command(challenge.getChallengeId(), validJws(challenge), DEVICE_SECRET)), AuthErrorCode.CHALLENGE_EXPIRED);
		assertThat(biometricChallenges.consume(challenge.getChallengeId())).isPresent();
		verify(users, never()).reserveAttempt(any(), anyInt());
	}

	@Test
	@DisplayName("만료된 비밀번호면 서명이 맞아도 PASSWORD_CHANGE_REQUIRED(MFA 챌린지는 소진, 변경 때 현재 비밀번호 필요)")
	void expiredPasswordRequiresChange() {
		givenChallenge(user(1, 0, now.minusDays(91)), enrolledInfo());
		PasswordChangeChallenge pwc = PasswordChangeChallenge.with().userId(USER_ID).challengeToken("pwc")
				.reason(PasswordChangeReason.PASSWORD_EXPIRED).create();
		given(challenges.issuePasswordChange(USER_ID, DEVICE, PasswordChangeReason.PASSWORD_EXPIRED)).willReturn(pwc);

		assertThat(verifyFresh(DEVICE_SECRET)).isInstanceOf(LoginStep.PasswordChangeRequired.class);
		verify(challenges).consume(any());
		verify(infos).markBiometricUsed(USER_ID, DEVICE_ID, Sha256.hex(DEVICE_SECRET), keyId(), now);
		verifyNoInteractions(completion);
	}

	private LoginStep verifyFresh(String deviceSecret) {
		BiometricChallengeResult challenge = issue(MFA_JTI);
		return service.verify(command(challenge.getChallengeId(), validJws(challenge), deviceSecret));
	}

	private String keyId() {
		return BiometricKey.parse(BiometricTestKeys.publicKey(pair)).keyId();
	}

	private BiometricChallengeResult issue(String mfaJti) {
		return biometricChallenges.issue(BiometricPurpose.LOGIN, Sha256.hex(DEVICE_ID), USER_ID, mfaJti, null);
	}

	private String validJws(BiometricChallengeResult challenge) {
		return BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant());
	}

	/** loadMfa 가 돌려줄 검증된 MFA 챌린지(로그인 1단계의 기기·jti) */
	private void givenChallenge(User user, UserInfo info) {
		ChallengeClaims claims = ChallengeClaims.with().userId(USER_ID).jti(MFA_JTI).device(DEVICE).expiresAt(now.plusMinutes(5)).create();
		given(challenges.loadMfa(TOKEN)).willReturn(Challenge.with().claims(claims).user(user).info(info).create());
	}

	private static BiometricVerifyCommand command(String challengeId, String jws, String deviceSecret) {
		return BiometricVerifyCommand.with().challengeToken(TOKEN).challengeId(challengeId).jws(jws).deviceSecret(deviceSecret).create();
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
