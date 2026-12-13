package com.korpay.merchant.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.BiometricKey;
import com.korpay.merchant.auth.domain.model.BiometricPurpose;
import com.korpay.merchant.auth.domain.model.BiometricTestKeys;
import com.korpay.merchant.auth.domain.model.StepUpPurpose;
import com.korpay.merchant.auth.infrastructure.biometric.BiometricSignatureVerifier;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.support.security.Sha256;
import com.korpay.merchant.user.domain.exception.UserErrorCode;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository.BiometricKeyRecord;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 생체 키 등록: 이 세션·이 기기의 등록 챌린지 → 등록 기기 + 기기 비밀키 → MESSAGE → 키 보유 서명 → 조건부 저장 */
class BiometricEnrollServiceTest {

	private static final String USER_ID = "unit_user";
	private static final String DEVICE_ID = "device-1";
	private static final String DEVICE_SECRET = "device-secret";

	private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final UserInfoRepository infos = mock(UserInfoRepository.class);
	private final BiometricChallengeService challenges =
			new BiometricChallengeService(InMemoryBiometricChallengeStore.create(), BiometricTestKeys.PROPS, clock);
	private final StepUpService stepUps = mock(StepUpService.class);
	private final AccountLockService accountLock = mock(AccountLockService.class);
	private final BiometricEnrollService service = new BiometricEnrollService(infos, challenges,
			new BiometricSignatureVerifier(BiometricTestKeys.PROPS, clock), stepUps, accountLock, clock);

	private final AuthUser auth = authUser("jti-1");
	private final KeyPair pair = BiometricTestKeys.p256();

	@BeforeEach
	void setUp() {
		given(infos.find(USER_ID)).willReturn(Optional.of(
				UserInfo.with().userId(USER_ID).deviceId(DEVICE_ID).deviceSecretHash(Sha256.hex(DEVICE_SECRET)).create()));
		given(accountLock.requireUsable(USER_ID)).willReturn(user(1));
		given(infos.enrollBiometric(any(), any(), any(), any(), any(), any())).willReturn(true);
	}

	@Test
	@DisplayName("잠기거나 정지된 계정은 남은 토큰으로 등록 챌린지·등록을 할 수 없다(로그인과 같은 400 ACCOUNT_SUSPENDED 등)")
	void rejectsUnusableAccount() {
		BiometricChallengeResult issued = service.issueEnrollChallenge(auth);
		willThrow(new BusinessException(AuthErrorCode.ACCOUNT_SUSPENDED)).given(accountLock).requireUsable(any());

		assertError(() -> service.issueEnrollChallenge(auth), AuthErrorCode.ACCOUNT_SUSPENDED);
		assertError(() -> service.enroll(auth, command(issued, BiometricTestKeys.jws(pair, issued.getClaims(), clock.instant()))),
				AuthErrorCode.ACCOUNT_SUSPENDED);
		verify(infos, never()).enrollBiometric(any(), any(), any(), any(), any(), any());
	}

	@Test
	@DisplayName("등록 챌린지를 새 키로 서명하면 저장하고 서버가 만든 키 ID 를 돌려준다(확인한 기기·비밀키 해시를 조건으로)")
	void enrolls() {
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);

		String keyId = service.enroll(auth, command(challenge, BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant())));

		String expectedKeyId = BiometricKey.parse(BiometricTestKeys.publicKey(pair)).keyId();
		assertThat(keyId).isEqualTo(expectedKeyId);
		verify(infos).enrollBiometric(eq(USER_ID), eq(DEVICE_ID), eq(Sha256.hex(DEVICE_SECRET)), isNull(),
				eq(BiometricKeyRecord.of(expectedKeyId, BiometricTestKeys.publicKey(pair), "ANDROID")),
				eq(LocalDateTime.now(clock)));
	}

	@Test
	@DisplayName("다른 세션(jti)·다른 용도·이미 쓴 챌린지는 400 BIOMETRIC_CHALLENGE_INVALID")
	void foreignChallengeRejected() {
		BiometricChallengeResult otherSession = service.issueEnrollChallenge(authUser("jti-old"));
		BiometricChallengeResult login = challenges.issue(BiometricPurpose.LOGIN, Sha256.hex(DEVICE_ID), null, null, null);
		BiometricChallengeResult used = service.issueEnrollChallenge(auth);
		service.enroll(auth, command(used, BiometricTestKeys.jws(pair, used.getClaims(), clock.instant())));

		assertError(() -> service.enroll(auth, command(otherSession, BiometricTestKeys.jws(pair, otherSession.getClaims(), clock.instant()))),
				AuthErrorCode.BIOMETRIC_CHALLENGE_INVALID);
		assertError(() -> service.enroll(auth, command(login, BiometricTestKeys.jws(pair, login.getClaims(), clock.instant()))),
				AuthErrorCode.BIOMETRIC_CHALLENGE_INVALID);
		assertError(() -> service.enroll(auth, command(used, BiometricTestKeys.jws(pair, used.getClaims(), clock.instant()))),
				AuthErrorCode.BIOMETRIC_CHALLENGE_INVALID);
	}

	@Test
	@DisplayName("기기 비밀키가 틀리면 400 DEVICE_NOT_VERIFIED, 저장하지 않는다")
	void wrongDeviceSecret() {
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);
		BiometricEnrollCommand cmd = BiometricEnrollCommand.with().challengeId(challenge.getChallengeId())
				.publicKey(BiometricTestKeys.publicKey(pair)).jws(BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()))
				.deviceSecret("wrong").platform("ANDROID").create();

		assertError(() -> service.enroll(auth, cmd), UserErrorCode.DEVICE_NOT_VERIFIED);
		verify(infos, never()).enrollBiometric(any(), any(), any(), any(), any(), any());
	}

	@Test
	@DisplayName("TOTP 사용자는 400 UNSUPPORTED_LOGIN_TYPE")
	void totpRejected() {
		given(accountLock.requireUsable(USER_ID)).willReturn(user(0));
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);

		assertError(() -> service.enroll(auth, command(challenge, BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()))),
				AuthErrorCode.UNSUPPORTED_LOGIN_TYPE);
	}

	@Test
	@DisplayName("다른 키로 서명했으면(키 보유 증명 실패) 400 BIOMETRIC_KEY_INVALID")
	void signatureByOtherKey() {
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);

		assertError(() -> service.enroll(auth, command(challenge, BiometricTestKeys.jws(BiometricTestKeys.p256(), challenge.getClaims(), clock.instant()))),
				AuthErrorCode.BIOMETRIC_KEY_INVALID);
	}

	@Test
	@DisplayName("챌린지 발급 뒤 키가 해제됐으면(발급 때 키 ID 와 다름) 400 BIOMETRIC_CHALLENGE_INVALID, 저장하지 않는다")
	void keyRemovedAfterChallengeRejected() {
		givenInfo("old-key-id");
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);
		givenInfo(null); // DELETE /api/users/me/biometric

		assertError(() -> service.enroll(auth, command(challenge, BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()))),
				AuthErrorCode.BIOMETRIC_CHALLENGE_INVALID);
		verify(infos, never()).enrollBiometric(any(), any(), any(), any(), any(), any());
	}

	@Test
	@DisplayName("재등록은 발급 때 키 ID 를 조건으로 저장한다(그 사이 해제와 겹치면 UPDATE 0건)")
	void reEnrollUsesKeyIdCondition() {
		givenInfo("old-key-id");
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);

		service.enroll(auth, command(challenge, BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant())));

		verify(infos).enrollBiometric(eq(USER_ID), eq(DEVICE_ID), eq(Sha256.hex(DEVICE_SECRET)), eq("old-key-id"), any(), any());
	}

	private void givenInfo(@Nullable String bioKeyId) {
		given(infos.find(USER_ID)).willReturn(Optional.of(UserInfo.with().userId(USER_ID).deviceId(DEVICE_ID)
				.deviceSecretHash(Sha256.hex(DEVICE_SECRET)).bioKeyId(bioKeyId).bioPublicKey(bioKeyId == null ? null : "pk").create()));
	}

	@Test
	@DisplayName("확인한 뒤 기기가 바뀌어 조건부 UPDATE 가 0건이면 400 DEVICE_NOT_FOUND")
	void deviceChangedDuringEnroll() {
		given(infos.enrollBiometric(any(), any(), any(), any(), any(), any())).willReturn(false);
		BiometricChallengeResult challenge = service.issueEnrollChallenge(auth);

		assertError(() -> service.enroll(auth, command(challenge, BiometricTestKeys.jws(pair, challenge.getClaims(), clock.instant()))),
				UserErrorCode.DEVICE_NOT_FOUND);
	}

	@Test
	@DisplayName("기기 없이 발급된 토큰은 챌린지도 받을 수 없다(400 DEVICE_REQUIRED)")
	void tokenWithoutDevice() {
		AuthUser noDevice = AuthUser.with().userId(USER_ID).jti("jti-1").authTime(clock.instant()).expiresAt(clock.instant()).create();

		assertError(() -> service.issueEnrollChallenge(noDevice), UserErrorCode.DEVICE_NOT_IN_TOKEN);
	}

	@Test
	@DisplayName("로그인 직후가 아니고 본인 확인도 없으면 400 STEP_UP_REQUIRED, 챌린지를 발급하지 않는다")
	void stepUpRequired() {
		willThrow(new BusinessException(AuthErrorCode.STEP_UP_REQUIRED)).given(stepUps).requireRecentAuth(auth, StepUpPurpose.BIO_ENROLL);

		assertError(() -> service.issueEnrollChallenge(auth), AuthErrorCode.STEP_UP_REQUIRED);
		verify(infos, never()).find(any());
	}

	private BiometricEnrollCommand command(BiometricChallengeResult challenge, String jws) {
		return BiometricEnrollCommand.with().challengeId(challenge.getChallengeId()).publicKey(BiometricTestKeys.publicKey(pair))
				.jws(jws).deviceSecret(DEVICE_SECRET).platform("ANDROID").create();
	}

	private AuthUser authUser(String jti) {
		return AuthUser.with().userId(USER_ID).deviceIdHash(Sha256.hex(DEVICE_ID)).jti(jti).authTime(clock.instant()).expiresAt(clock.instant()).create();
	}

	private static User user(int loginType) {
		return User.with().userId(USER_ID).loginTypeCode(loginType).userType(1).oldPasswords(List.of()).useType(UseType.ACTIVE).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
