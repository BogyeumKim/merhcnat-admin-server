package com.korpay.merchant.support.security;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * 인증 감사 로그({@link AuthAuditFilter})에 남길 값을 요청 속성에 모은다. 처리하는 쪽은 아는 값만 기록하고, 필터가 요청 끝에 한 줄로 쓴다.
 * 원문 아이디·기기 ID 는 넣지 않는다. 요청 스레드 밖에서는 아무것도 하지 않는다.
 */
@UtilityClass
public class AuthAuditContext {

	static final String USER = AuthAuditContext.class.getName() + ".user";
	static final String DEVICE = AuthAuditContext.class.getName() + ".device";
	static final String RESULT = AuthAuditContext.class.getName() + ".result";
	static final String INTEGRITY = AuthAuditContext.class.getName() + ".integrity";
	static final String INTEGRITY_REASON = AuthAuditContext.class.getName() + ".integrityReason";
	static final String ATTEMPT = AuthAuditContext.class.getName() + ".attempt";
	static final String REASON = AuthAuditContext.class.getName() + ".reason";
	static final String KEY = AuthAuditContext.class.getName() + ".key";
	static final String PLATFORM = AuthAuditContext.class.getName() + ".platform";

	/** 로그인 시도 ID 의 MDC 키. 운영 JSON 로그(ECS)에서는 그 요청의 모든 로그 줄에 필드로 붙는다 */
	public static final String ATTEMPT_MDC_KEY = "loginAttempt";

	private static final int DEVICE_HASH_PREFIX = 8;
	private static final int ATTEMPT_HASH_PREFIX = 12;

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

	/**
	 * 기기 무결성 판정(PASSED / FAILED / MISSING / ATTESTATION_REQUIRED / ERROR / UNVERIFIED)과 내부 사유(예: DEVICE_NOT_TRUSTED).
	 * 토큰·nonce·키 값은 남기지 않는다
	 */
	public void integrity(String verdict, @Nullable String reason) {
		put(INTEGRITY, verdict);
		if (reason != null) {
			put(INTEGRITY_REASON, reason);
		}
	}

	/** 응답에는 합쳐 둔 실패의 내부 사유·통과 경로(예: BIOMETRIC_INVALID 중 SIGNATURE_INVALID). 비밀 값은 넣지 않는다 */
	public void reason(String reason) {
		put(REASON, reason);
	}

	/** 생체 키 ID 앞부분(BiometricKey.shortId, 8자)과 플랫폼(IOS / ANDROID, 모르면 생략). 공개키·서명 값은 남기지 않는다 */
	public void biometricKey(String shortKeyId, @Nullable String platform) {
		put(KEY, shortKeyId);
		if (platform != null) {
			put(PLATFORM, platform);
		}
	}

	/**
	 * 로그인 시도 ID(att) = 챌린지 jti 의 SHA-256 앞 12자. 같은 MFA 챌린지를 쓰는 login → otp·biometric 요청을 하나로 묶는다
	 * (jti 원문은 남기지 않음). 한 요청에서는 처음 값을 유지한다(otp/verify 가 pwc 를 발급해도 MFA att).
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
