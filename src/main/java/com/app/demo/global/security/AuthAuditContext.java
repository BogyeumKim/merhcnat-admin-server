package com.app.demo.global.security;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * 인증 감사 로그({@link AuthAuditFilter})에 남길 값을 요청 속성에 모아 두는 곳.
 * 요청을 처리하는 쪽(로그인 서비스·챌린지 검증·JWT 필터·예외 처리기)은 아는 값만 기록하고, 로그는 필터가 요청 끝에 한 줄로 남긴다.
 * 원문 아이디·기기 ID 는 저장하지 않는다(마스킹·해시 앞자리만).
 * 요청 스레드 밖(배치·비동기)에서 호출하면 요청 속성이 없어 아무것도 기록하지 않는다(예외 없이 무시).
 */
@UtilityClass
public class AuthAuditContext {

	static final String USER = AuthAuditContext.class.getName() + ".user";
	static final String DEVICE = AuthAuditContext.class.getName() + ".device";
	static final String RESULT = AuthAuditContext.class.getName() + ".result";
	static final String INTEGRITY = AuthAuditContext.class.getName() + ".integrity";
	static final String ATTEMPT = AuthAuditContext.class.getName() + ".attempt";
	static final String REASON = AuthAuditContext.class.getName() + ".reason";
	static final String KEY = AuthAuditContext.class.getName() + ".key";
	static final String PLATFORM = AuthAuditContext.class.getName() + ".platform";

	/** 로그인 시도 ID 의 MDC 키. 운영 JSON 로그(ECS)에서는 그 요청의 모든 로그 줄에 필드로 붙는다 */
	public static final String ATTEMPT_MDC_KEY = "loginAttempt";

	private static final int DEVICE_HASH_PREFIX = 8;
	private static final int ATTEMPT_HASH_PREFIX = 12;
	private static final int KEY_ID_PREFIX = 8;

	/** 요청 주체: 마스킹한 아이디와 기기 ID 해시 앞 8자 */
	public void subject(String maskedUserId, @Nullable String deviceIdHash) {
		put(USER, maskedUserId);
		if (deviceIdHash != null) {
			put(DEVICE, deviceIdHash.substring(0, Math.min(DEVICE_HASH_PREFIX, deviceIdHash.length())));
		}
	}

	/** 결과 code (SUCCESS / MFA_REQUIRED / PASSWORD_CHANGE_REQUIRED / 오류 code) */
	public void result(String code) {
		put(RESULT, code);
	}

	/** 기기 무결성 검증 결과 (PASSED / FAILED / MISSING / UNVERIFIED). 토큰·nonce 값은 남기지 않는다 */
	public void integrity(String verdict) {
		put(INTEGRITY, verdict);
	}

	/**
	 * 응답에는 드러내지 않는 내부 실패 사유. 응답 code 를 하나로 합친 실패(예: 생체 BIOMETRIC_INVALID)를 감사 로그에서 나눠 보기 위해 쓴다
	 * (예: 기기 비밀키 불일치와 서명 불일치(의심 신호) 구분). 비밀 값은 넣지 않는다.
	 */
	public void reason(String reason) {
		put(REASON, reason);
	}

	/** 생체 키 ID(공개키 SHA-256 hex) 앞 8자와 플랫폼(IOS / ANDROID, 모르면 생략). 공개키·서명 값은 남기지 않는다 */
	public void biometricKey(String keyId, @Nullable String platform) {
		put(KEY, keyId.substring(0, Math.min(KEY_ID_PREFIX, keyId.length())));
		if (platform != null) {
			put(PLATFORM, platform);
		}
	}

	/**
	 * 로그인 시도 ID(att): 챌린지 jti 의 SHA-256 앞 12자. login(MFA_REQUIRED) → otp/send → otp/verify 는 같은 MFA 챌린지를 쓰므로
	 * 같은 att 로 묶인다(요청마다 다른 traceId 와 달리 로그인 1회를 잇는 값). jti 원문은 챌린지 소진 대조값이라 남기지 않는다.
	 * 한 요청에서는 처음 기록한 값을 유지한다: otp/verify 가 비밀번호 변경 챌린지(새 jti)를 발급해도 그 줄은 MFA 의 att 로 남고,
	 * 이후 password/temp 는 비밀번호 변경 챌린지의 att 로 따로 묶인다.
	 */
	public void loginAttempt(String challengeJti) {
		RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
		if (attributes == null || attributes.getAttribute(ATTEMPT, RequestAttributes.SCOPE_REQUEST) != null) {
			return;
		}
		String attempt = Sha256.hex(challengeJti).substring(0, ATTEMPT_HASH_PREFIX);
		attributes.setAttribute(ATTEMPT, attempt, RequestAttributes.SCOPE_REQUEST);
		MDC.put(ATTEMPT_MDC_KEY, attempt); // AuthAuditFilter 가 요청 끝에 지운다
	}

	private void put(String name, String value) {
		RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
		if (attributes != null) {
			attributes.setAttribute(name, value, RequestAttributes.SCOPE_REQUEST);
		}
	}
}
