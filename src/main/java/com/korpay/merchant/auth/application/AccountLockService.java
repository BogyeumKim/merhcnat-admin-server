package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.policy.AccountPolicy;
import com.korpay.merchant.auth.support.IdMasking;
import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 계정 상태 검사와 잠금 정책.
 * id/pw·OTP·생체 서명·본인 확인 OTP·현재 비밀번호 오류를 하나의 횟수로 합산하고, 한도에 도달하면 400 ACCOUNT_LOCKED 로 차단한다(관리자 해제).
 *
 * <p>비밀 값 비교는 "예약 → 비교 → 성공 시 환불" 순서로 한다. 비교하기 전에 오류 횟수를 원자적으로 +1 해 두므로
 * 동시 요청이 몰려도 한도(max)를 넘는 비교는 일어나지 않는다.
 *
 * <p>잠긴 계정은 비밀번호를 더 비교하지 않는다. 비교하면 잠근 뒤에도 "맞음/틀림" 응답 차이로 비밀번호를 무제한 대입할 수 있다.
 * 잠기는 순간 기존 로그인 세션도 끊는다.
 *
 * <p>실패 횟수 증가는 예외가 던져져도 반드시 남아야 하므로 의도적으로 {@code @Transactional} 을 쓰지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AccountLockService {

	/** 없는 아이디 처리 시 비교 대상으로 쓰는 임의 해시(응답 시간 맞춤용) */
	private static final byte[] DUMMY_HASH = PasswordHash.of("dummy-password").getBytes(StandardCharsets.UTF_8);

	private final UserRepository users;
	private final UserInfoRepository infos;
	private final SessionService sessions;
	private final AuthProperties authProps;
	private final Clock clock;

	/**
	 * 로그인 1단계의 비밀번호 확인. 틀리면 없는 아이디와 같은 401 INVALID_CREDENTIALS(data 없음)를 던진다.
	 * 한도에 도달해 잠기는 순간과 이미 잠긴 계정은 비밀번호와 관계없이 400 ACCOUNT_LOCKED 다(잠긴 계정의 존재는 드러난다).
	 */
	public void verifyLoginPassword(User user, String password) {
		String userId = user.getUserId();
		if (!users.reserveAttempt(userId, maxFailCount())) {
			throw alreadyLocked(userId); // 이미 잠긴 계정: 비밀번호를 비교하지 않는다(대입 방지)
		}
		if (user.passwordMatches(password)) {
			users.refundAttempt(userId);
			return;
		}
		if (remainingAttempts(userId) <= 0) {
			throw lockNow(userId);
		}
		throw invalidCredentials();
	}

	/**
	 * 없는 아이디의 로그인 실패. 있는 아이디가 틀렸을 때와 같은 단계(조건부 UPDATE → 해시 비교 → 횟수 조회)를 거쳐
	 * 응답 시간으로 아이디 존재를 알 수 없게 한다. 행이 없으므로 실제로 바뀌는 데이터는 없다.
	 */
	public BusinessException unknownUser(String userId, String password) {
		users.reserveAttempt(userId, maxFailCount());
		MessageDigest.isEqual(PasswordHash.of(password).getBytes(StandardCharsets.UTF_8), DUMMY_HASH);
		users.failCount(userId);
		return invalidCredentials();
	}

	/**
	 * 비밀번호를 이미 확인한 단계(OTP·현재 비밀번호)의 비밀 값 확인. 틀리면 남은 횟수를 담은 호출자의 예외를,
	 * 한도에 도달하면 400 ACCOUNT_LOCKED 를 던진다.
	 */
	public void verifySecret(String userId, BooleanSupplier matches, IntFunction<BusinessException> onFailure) {
		verifySecretAndGet(userId, () -> matches.getAsBoolean() ? Optional.of(Boolean.TRUE) : Optional.empty(), onFailure);
	}

	/** {@link #verifySecret} 와 같되, 일치했을 때 찾은 값(예: TOTP time-step)을 돌려준다. */
	public <T> T verifySecretAndGet(String userId, Supplier<Optional<T>> match, IntFunction<BusinessException> onFailure) {
		if (!users.reserveAttempt(userId, maxFailCount())) {
			throw alreadyLocked(userId);
		}
		Optional<T> matched = match.get();
		if (matched.isPresent()) {
			users.refundAttempt(userId);
			return matched.get();
		}
		int remaining = remainingAttempts(userId);
		if (remaining <= 0) {
			throw lockNow(userId);
		}
		throw onFailure.apply(remaining);
	}

	/**
	 * 인증(2단계·본인 확인) 성공 뒤 오류 횟수를 0 으로. 그 사이 다른 요청으로 잠겼으면 풀지 않고 400 ACCOUNT_LOCKED 를 던진다
	 * (무조건 0 으로 쓰면 동시에 일어난 잠금이 풀린다).
	 */
	public void clearFailCount(String userId) {
		if (!users.resetFailCount(userId, maxFailCount())) {
			throw alreadyLocked(userId);
		}
	}

	/**
	 * 로그인 상태의 계정 작업(본인 확인·생체 등록·비밀번호 변경) 전 확인: 사용자 → 잠금 → 이용 가능.
	 * 토큰의 사용자가 없으면 401 UNAUTHORIZED.
	 */
	public User requireUsable(String userId) {
		User user = users.findById(userId).orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		checkLocked(user);
		checkUsable(user);
		return user;
	}

	/** 이미 잠긴 계정이면 400 ACCOUNT_LOCKED (챌린지 단계 진입 시 확인. 비밀번호를 이미 확인한 뒤라 잠금 사실을 알려도 된다) */
	public void checkLocked(User user) {
		if (user.isLocked(maxFailCount())) {
			throw alreadyLocked(user.getUserId());
		}
	}

	/** 정지(400 ACCOUNT_SUSPENDED)/삭제(없는 계정과 같은 401) 이용자 차단. 실패 횟수에는 합산하지 않는다. */
	public void checkUsable(User user) {
		Optional<ErrorCode> rejection = AccountPolicy.checkUsable(user);
		if (rejection.isPresent()) {
			throw new BusinessException(rejection.orElseThrow());
		}
	}

	/** 아이디가 없거나 비밀번호가 틀린 경우의 공통 응답. 계정 존재를 드러내지 않도록 data 를 싣지 않는다. */
	public static BusinessException invalidCredentials() {
		return new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
	}

	private int maxFailCount() {
		return authProps.getMaxFailCount();
	}

	private int remainingAttempts(String userId) {
		return maxFailCount() - users.failCount(userId);
	}

	/** 한도에 도달한 시각을 기록하고 로그인 세션을 끊은 뒤 400 ACCOUNT_LOCKED 예외를 만든다. */
	private BusinessException lockNow(String userId) {
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		infos.markLocked(userId, now);
		sessions.end(userId); // 잠긴 계정의 기존 토큰도 즉시 무효(SESSION_EXPIRED)
		return lockedError(userId, now);
	}

	private BusinessException alreadyLocked(String userId) {
		LocalDateTime lockedAt = infos.find(userId).map(UserInfo::getLockedAt).orElse(null);
		return lockedError(userId, lockedAt);
	}

	/** data 에 마스킹된 아이디와 잠긴 시각(ISO-8601 + 오프셋, 기록이 없으면 null)을 담는다. */
	private BusinessException lockedError(String userId, @Nullable LocalDateTime lockedAt) {
		String iso = lockedAt == null ? null
				: lockedAt.atZone(clock.getZone()).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
		return new BusinessException(AuthErrorCode.ACCOUNT_LOCKED, ErrorData.locked(IdMasking.mask(userId), iso));
	}
}
