package com.korpay.merchant.support.logging;

import com.korpay.merchant.support.security.AuthUser;
import com.korpay.merchant.support.security.Sha256;
import lombok.experimental.UtilityClass;
import org.slf4j.MDC;

/**
 * 요청의 모든 로그 줄(앱 로그·Logbook·AUTH_AUDIT·오류 WARN)에 붙는 MDC 값(사용자 결정 2026-12-13, 서비스 로그를 ClickStack 에서 사용자·IP 로 조회).
 * 키 이름은 ECS 필드 이름이라 운영 JSON 로그(Boot ECS 형식은 점을 중첩 객체로 쓴다)에서 {@code user.id}·{@code client.ip} 등으로 바로 검색된다.
 * <ul>
 *   <li>{@code client.ip}: 접속 공인 IP(Tomcat RemoteIpValve 가 신뢰 프록시의 X-Real-IP 로 정한 값). 요청 시작에 넣는다.</li>
 *   <li>{@code user.id}: 로그인 아이디 원문(사용자 결정). Access-Token 이 현재 세션으로 인증된 요청, 그리고 로그인 단계 요청
 *       (login 은 입력한 아이디 그대로 — 없는 아이디·오타도 남겨 "왜 틀렸는지" 추적, 사용자 결정 2026-12-13 / otp·생체·password/temp 는 챌린지 토큰의 아이디).</li>
 *   <li>{@code session.id}: Access-Token jti 의 SHA-256 앞 12자(로그인 1회 = 세션 1개, jti 원문은 남기지 않음).</li>
 *   <li>{@code device.id}: 기기 ID 해시 앞 8자(감사 로그 device 와 같은 값, 기기 ID 원문은 남기지 않음).</li>
 * </ul>
 * 값은 {@link RequestLogContextFilter} 가 요청 끝에 모두 지운다(스레드 재사용 시 다음 요청으로 새지 않게).
 */
@UtilityClass
public class RequestLogContext {

	public static final String CLIENT_IP = "client.ip";
	public static final String USER_ID = "user.id";
	public static final String SESSION_ID = "session.id";
	public static final String DEVICE_ID = "device.id";

	private static final int SESSION_HASH_PREFIX = 12;
	private static final int DEVICE_HASH_PREFIX = 8;

	/** 요청 시작: 접속 IP */
	static void start(String clientIp) {
		MDC.put(CLIENT_IP, clientIp);
	}

	/** 로그인 단계 요청의 아이디(login 은 입력값 그대로, 이후 단계는 챌린지 토큰의 아이디). 세션은 아직 없다 */
	public static void loginUser(String userId) {
		MDC.put(USER_ID, userId);
	}

	/** 현재 세션으로 인증된 요청의 사용자·세션·기기 */
	public static void authenticated(AuthUser user) {
		MDC.put(USER_ID, user.getUserId());
		MDC.put(SESSION_ID, Sha256.hex(user.getJti()).substring(0, SESSION_HASH_PREFIX));
		String deviceIdHash = user.getDeviceIdHash();
		if (deviceIdHash != null) {
			MDC.put(DEVICE_ID, prefix(deviceIdHash, DEVICE_HASH_PREFIX));
		}
	}

	/** 요청 끝: 이 클래스가 넣은 값을 모두 지운다 */
	static void clear() {
		MDC.remove(CLIENT_IP);
		MDC.remove(USER_ID);
		MDC.remove(SESSION_ID);
		MDC.remove(DEVICE_ID);
	}

	private static String prefix(String value, int length) {
		return value.substring(0, Math.min(length, value.length()));
	}
}
