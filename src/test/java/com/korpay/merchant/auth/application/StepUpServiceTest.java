package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.otp.OtpProperties;

import static com.korpay.merchant.auth.application.OtpServiceFixture.CLOCK;
import static com.korpay.merchant.auth.application.OtpServiceFixture.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.korpay.merchant.auth.infrastructure.otp.OtpHasher;
import com.korpay.merchant.auth.infrastructure.redis.StepUpStore;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.BiometricTestKeys;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.domain.model.StepUpPurpose;
import com.korpay.merchant.auth.domain.model.StepUpSession;
import com.korpay.merchant.auth.infrastructure.otp.OtpSender;
import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.support.security.AuthUser;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 본인 확인(step-up): recent-auth 판정 → 시작 → 발송(세션당 횟수) → 확인(로그인과 같은 실패 횟수) → 성공 표시 1회 소진 */
class StepUpServiceTest {

	private static final String JTI = "session-jti";
	private static final String CODE_HASH = "hash-of-000000";

	private final OtpSender sender = mock(OtpSender.class);
	private final OtpHasher hasher = mock(OtpHasher.class);
	private final AccountLockService accountLock = mock(AccountLockService.class);
	private final Map<String, StepUpSession> sessions = new HashMap<>();
	private final Map<String, Long> sends = new HashMap<>();
	private final Map<String, StepUpPurpose> verified = new HashMap<>();
	private final StepUpStore store = inMemoryStore(sessions, sends, verified);
	private final OtpProperties otpProps = new OtpProperties(6, 300, 900, 180, 60, 5, "test-hash-secret", "000000");
	private final StepUpService service = new StepUpService(store, sender, hasher, new OtpCodeGenerator(otpProps),
			accountLock, otpProps, BiometricTestKeys.PROPS, CLOCK);

	private final Instant now = CLOCK.instant();
	private final AuthUser oldLogin = auth(now.minusSeconds(301));

	@BeforeEach
	void setUp() {
		given(accountLock.requireUsable(USER_ID)).willReturn(OtpServiceFixture.user(1, false));
		given(hasher.hash(USER_ID, "000000")).willReturn(CODE_HASH);
		given(hasher.matches(eq(USER_ID), anyString(), eq(CODE_HASH))).willAnswer(call -> "000000".equals(call.getArgument(1)));
		// 실제 잠금 서비스처럼: 일치하면 통과, 아니면 남은 횟수 4 로 호출자의 예외
		willAnswer(call -> {
			BooleanSupplier matches = call.getArgument(1);
			IntFunction<BusinessException> onFailure = call.getArgument(2);
			if (!matches.getAsBoolean()) {
				throw onFailure.apply(4);
			}
			return null;
		}).given(accountLock).verifySecret(eq(USER_ID), any(), any());
	}

	@Test
	@DisplayName("recent-auth: 2단계 인증(auth_time) 뒤 300초까지는 본인 확인 없이 통과(성공 표시는 건드리지 않음), 301초부터·auth_time 없는 토큰은 400 STEP_UP_REQUIRED")
	void recentAuthBoundary() {
		assertError(() -> service.requireRecentAuth(auth(null), StepUpPurpose.BIO_ENROLL), AuthErrorCode.STEP_UP_REQUIRED);
		store.markVerified(JTI, StepUpPurpose.BIO_ENROLL, Duration.ofMinutes(5));

		service.requireRecentAuth(auth(now.minusSeconds(300)), StepUpPurpose.BIO_ENROLL);

		assertThat(verified).containsKey(JTI);
		service.requireRecentAuth(oldLogin, StepUpPurpose.BIO_ENROLL); // 표시 소진으로 통과
		assertError(() -> service.requireRecentAuth(oldLogin, StepUpPurpose.BIO_ENROLL), AuthErrorCode.STEP_UP_REQUIRED);
	}

	@Test
	@DisplayName("시작 → 발송 → 확인: 수단 목록, 해시만 저장, 성공하면 진행 상태 삭제·실패 횟수 0·등록용 성공 표시(300초)")
	void startSendVerify() {
		StepUpStartResult started = service.start(oldLogin);
		assertThat(started.getChannels()).extracting(ChannelOption::getChannel).containsExactly(OtpChannel.KAKAO, OtpChannel.SMS);
		assertThat(started.getExpiresInSeconds()).isEqualTo(300);

		StepUpSentResult sent = service.send(oldLogin, send(OtpChannel.SMS));
		assertThat(sent.getExpiresInSeconds()).isEqualTo(180);
		assertThat(sent.getResendAfterSeconds()).isEqualTo(60);
		assertThat(sessions.get(JTI).getOtpHash()).isEqualTo(CODE_HASH);
		verify(sender).send(eq(OtpChannel.SMS), anyString(), eq("000000"));

		long ttl = service.verify(oldLogin, verifyCmd("000000"));

		assertThat(ttl).isEqualTo(300);
		assertThat(sessions).doesNotContainKey(JTI);
		verify(accountLock).clearFailCount(USER_ID);
		service.requireRecentAuth(oldLogin, StepUpPurpose.BIO_ENROLL);
		assertError(() -> service.requireRecentAuth(oldLogin, StepUpPurpose.BIO_ENROLL), AuthErrorCode.STEP_UP_REQUIRED); // 1회만
	}

	@Test
	@DisplayName("인증번호 불일치는 400 STEP_UP_OTP_INVALID(남은 횟수), 로그인과 같은 verifySecret 으로 합산하고 성공 표시는 없다")
	void wrongOtp() {
		service.start(oldLogin);
		service.send(oldLogin, send(OtpChannel.SMS));

		assertThatThrownBy(() -> service.verify(oldLogin, verifyCmd("111111")))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.STEP_UP_OTP_INVALID);
					assertThat(e.getData()).isInstanceOfSatisfying(ErrorData.class, d -> assertThat(d.getRemainingAttempts()).isEqualTo(4));
				});
		verify(accountLock).verifySecret(eq(USER_ID), any(), any());
		verify(accountLock, never()).clearFailCount(any());
		assertThat(verified).isEmpty();
	}

	@Test
	@DisplayName("시작하지 않았거나·다른 사용자 것·만료된 본인 확인은 400 STEP_UP_EXPIRED, 발송 전 확인은 400 STEP_UP_OTP_EXPIRED")
	void expiredOrMissing() {
		assertError(() -> service.send(oldLogin, send(OtpChannel.SMS)), AuthErrorCode.STEP_UP_EXPIRED);
		assertError(() -> service.verify(oldLogin, verifyCmd("000000")), AuthErrorCode.STEP_UP_EXPIRED);

		long t = now.getEpochSecond();
		store.save(JTI, stepUpSession("other_user", t, t + 300, null, 0), Duration.ofMinutes(5));
		assertError(() -> service.send(oldLogin, send(OtpChannel.SMS)), AuthErrorCode.STEP_UP_EXPIRED);
		store.save(JTI, stepUpSession(USER_ID, t - 400, t, CODE_HASH, t + 100), Duration.ofSeconds(1));
		assertError(() -> service.verify(oldLogin, verifyCmd("000000")), AuthErrorCode.STEP_UP_EXPIRED);

		service.start(oldLogin);
		assertError(() -> service.verify(oldLogin, verifyCmd("000000")), AuthErrorCode.STEP_UP_OTP_EXPIRED);
	}

	@Test
	@DisplayName("발송은 세션당 5회까지(다시 시작해도 줄지 않음), 6번째는 400 STEP_UP_SEND_LIMIT_EXCEEDED 이고 보내지 않는다")
	void sendLimitPerSession() {
		service.start(oldLogin);
		for (int i = 0; i < 5; i++) {
			service.send(oldLogin, send(OtpChannel.KAKAO));
		}
		service.start(oldLogin);

		assertError(() -> service.send(oldLogin, send(OtpChannel.KAKAO)), AuthErrorCode.STEP_UP_SEND_LIMIT_EXCEEDED);
		verify(sender, times(5)).send(any(), anyString(), anyString());
	}

	@Test
	@DisplayName("발송하면 진행 시간을 (인증번호 만료 + 60초)로 늘리되 시작 + 900초를 넘지 않는다")
	void extendsWithinCap() {
		long t = now.getEpochSecond();
		store.save(JTI, stepUpSession(USER_ID, t - 800, t + 10, null, 0), Duration.ofSeconds(10));

		service.send(oldLogin, send(OtpChannel.SMS));

		assertThat(sessions.get(JTI).getExpiresAt()).isEqualTo(t + 100); // 시작 + 900
		assertThat(sessions.get(JTI).getOtpExpiresAt()).isEqualTo(t + 180);
	}

	@Test
	@DisplayName("TOTP 계정은 본인 확인 대상이 아니다(400 UNSUPPORTED_LOGIN_TYPE), 쓸 수 없는 수단은 400 OTP_CHANNEL_INVALID")
	void rejectsUnsupported() {
		service.start(oldLogin);
		assertError(() -> service.send(oldLogin, send(OtpChannel.EMAIL)), AuthErrorCode.OTP_CHANNEL_INVALID);
		assertError(() -> service.send(oldLogin, StepUpSendCommand.with().create()), AuthErrorCode.OTP_CHANNEL_INVALID);

		given(accountLock.requireUsable(USER_ID)).willReturn(OtpServiceFixture.user(0, false));
		assertError(() -> service.start(oldLogin), AuthErrorCode.UNSUPPORTED_LOGIN_TYPE);
	}

	@Test
	@DisplayName("잠기거나 정지된 계정은 남은 토큰으로 시작·발송·확인할 수 없다(로그인과 같은 400 ACCOUNT_LOCKED·ACCOUNT_SUSPENDED)")
	void rejectsUnusableAccount() {
		service.start(oldLogin);
		service.send(oldLogin, send(OtpChannel.SMS));
		willThrow(new BusinessException(AuthErrorCode.ACCOUNT_SUSPENDED)).given(accountLock).requireUsable(any());

		assertError(() -> service.start(oldLogin), AuthErrorCode.ACCOUNT_SUSPENDED);
		assertError(() -> service.send(oldLogin, send(OtpChannel.SMS)), AuthErrorCode.ACCOUNT_SUSPENDED);
		assertError(() -> service.verify(oldLogin, verifyCmd("000000")), AuthErrorCode.ACCOUNT_SUSPENDED);
		verify(accountLock, never()).verifySecret(any(), any(), any());
	}

	@Test
	@DisplayName("확인 성공 순간 다른 요청으로 잠겼으면 잠금을 풀지 않고 400 ACCOUNT_LOCKED, 성공 표시도 남기지 않는다")
	void lockedMeanwhileLeavesNoMarker() {
		service.start(oldLogin);
		service.send(oldLogin, send(OtpChannel.SMS));
		willThrow(new BusinessException(AuthErrorCode.ACCOUNT_LOCKED)).given(accountLock).clearFailCount(USER_ID);

		assertError(() -> service.verify(oldLogin, verifyCmd("000000")), AuthErrorCode.ACCOUNT_LOCKED);
		assertThat(verified).isEmpty();
	}

	/** authTime = 2단계 인증 완료 시각(토큰 auth_time). null 이면 auth_time 이 없던 배포 전 토큰 */
	private AuthUser auth(@Nullable Instant authTime) {
		return AuthUser.with().userId(USER_ID).deviceIdHash("dvh").jti(JTI).authTime(authTime)
				.expiresAt(now.plusSeconds(86_400)).create();
	}

	private static StepUpSendCommand send(OtpChannel channel) {
		return StepUpSendCommand.with().channel(channel).create();
	}

	private static StepUpVerifyCommand verifyCmd(String otp) {
		return StepUpVerifyCommand.with().otp(otp).create();
	}

	private static void assertError(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}

	/** Redis 의 TTL 은 무시하고 GETDEL·INCR 의미만 흉내 내는 저장소 mock */
	private static StepUpStore inMemoryStore(Map<String, StepUpSession> sessions, Map<String, Long> sends,
			Map<String, StepUpPurpose> verified) {
		StepUpStore store = mock(StepUpStore.class);
		willAnswer(call -> sessions.put(call.getArgument(0), call.getArgument(1))).given(store).save(anyString(), any(), any());
		given(store.find(anyString())).willAnswer(call -> Optional.ofNullable(sessions.get(call.<String>getArgument(0))));
		willAnswer(call -> sessions.remove(call.<String>getArgument(0))).given(store).delete(anyString());
		given(store.incrementSends(anyString(), any())).willAnswer(call -> sends.merge(call.getArgument(0), 1L, Long::sum));
		willAnswer(call -> verified.put(call.getArgument(0), call.getArgument(1))).given(store).markVerified(anyString(), any(), any());
		given(store.consumeVerified(anyString(), any()))
				.willAnswer(call -> call.getArgument(1) == verified.remove(call.<String>getArgument(0)));
		return store;
	}

	private static StepUpSession stepUpSession(String userId, long startedAt, long expiresAt, @Nullable String otpHash, long otpExpiresAt) {
		return StepUpSession.with()
				.userId(userId)
				.startedAt(startedAt)
				.expiresAt(expiresAt)
				.otpHash(otpHash)
				.otpExpiresAt(otpExpiresAt)
				.create();
	}
}
