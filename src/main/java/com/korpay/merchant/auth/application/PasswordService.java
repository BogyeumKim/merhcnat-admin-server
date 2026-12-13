package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.infrastructure.jwt.TokenProvider;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.AccessToken;
import com.korpay.merchant.auth.domain.policy.PasswordPolicy;
import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.repository.UserInfoRepository;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * 비밀번호 변경(POST, Bearer). 현재 비밀번호 오류는 로그인과 같은 횟수에 합산(탈취 토큰 대입 방어), 규칙 위반·재사용은 합산 안 함.
 * 흐름 전체를 트랜잭션으로 묶지 않고, 성공 쓰기(저장 + 오류 횟수 초기화)는 UPDATE 한 문장.
 * 성공하면 같은 기기로 새 Access-Token 을 발급해 세션 교체(이전 토큰 SESSION_REPLACED, 기기 등록·비밀키 유지).
 */
@Service
@RequiredArgsConstructor
public class PasswordService {

	private final UserRepository users;
	private final UserInfoRepository infos;
	private final AccountLockService accountLock;
	private final SessionService sessions;
	private final TokenProvider tokens;
	private final Clock clock;

	/** 새 비밀번호 검증: 규칙 위반(400 PASSWORD_POLICY_VIOLATION) / 재사용 금지(400 PASSWORD_REUSED). 실패 횟수에는 합산하지 않는다. */
	public void checkNewPassword(User user, String newPassword) {
		List<String> violations = PasswordPolicy.violations(user.getUserId(), newPassword);
		if (!violations.isEmpty()) {
			throw new BusinessException(AuthErrorCode.PASSWORD_POLICY_VIOLATION, ErrorData.violations(violations));
		}
		// 재사용 금지: 현재 비밀번호 + 이전 비밀번호 3개(user.old_password1~3)
		if (user.passwordReused(newPassword)) {
			throw new BusinessException(AuthErrorCode.PASSWORD_REUSED);
		}
	}

	/**
	 * 로그인 사용자의 비밀번호 변경: 현재 비밀번호 확인 → 새 비밀번호 규칙/재사용 검사 → 저장(오류 횟수 초기화 포함) → 세션 교체.
	 *
	 * @return 교체된 세션의 새 Access-Token(응답 본문 accessToken)과 분석 사용자 ID(analyticsId)
	 */
	public PasswordChangeResult change(AuthUser auth, String currentPassword, String newPassword) {
		// ── [1단계] 본인: 기기 바인딩 → 사용자 → 잠금·이용 가능 → 현재 비밀번호(오류 합산) ──
		String deviceIdHash = requireDeviceBinding(auth);
		User user = accountLock.requireUsable(auth.getUserId()); // 정지·삭제된 사용자는 남은 토큰으로 비밀번호를 바꿀 수 없다
		accountLock.verifySecret(user.getUserId(), () -> user.passwordMatches(currentPassword),
				remaining -> new BusinessException(AuthErrorCode.CURRENT_PASSWORD_INVALID, ErrorData.remaining(remaining)));

		// ── [2단계] 새 비밀번호: 규칙 → 재사용 ──
		checkNewPassword(user, newPassword);

		// ── [3단계] 변경: 저장(본인 확인이 끝났으므로 누적 오류 횟수도 함께 0) → 세션 교체 ──
		users.changePassword(user.getUserId(), newPassword, LocalDateTime.now(clock));
		String analyticsId = infos.ensureAnalyticsId(user.getUserId(), UUID.randomUUID().toString());
		AccessToken token = reissueSession(user, deviceIdHash, auth.getAuthTime());
		return PasswordChangeResult.of(token, analyticsId);
	}

	/**
	 * 같은 기기로 새 토큰을 발급하고 세션을 교체한다. 이전 토큰(혹시 남은 다른 토큰 포함)은 즉시 무효가 된다.
	 * 2단계 인증 완료 시각(auth_time)은 이전 토큰의 값을 이어받는다 — 비밀번호(지식 요소)만으로 recent-auth 창이 다시 열리지 않게.
	 */
	private AccessToken reissueSession(User user, String deviceIdHash, @Nullable Instant authTime) {
		AccessToken token = tokens.createAccessToken(user.getUserId(), user.getUserType(), deviceIdHash, authTime);
		sessions.start(user.getUserId(), token, deviceIdHash);
		return token;
	}

	/** 새 토큰도 같은 기기에 묶어야 하므로 기기 해시가 없는 토큰은 거부한다(변경 전에 확인). */
	private static String requireDeviceBinding(AuthUser auth) {
		String deviceIdHash = auth.getDeviceIdHash();
		if (deviceIdHash == null) {
			throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
		}
		return deviceIdHash;
	}
}
