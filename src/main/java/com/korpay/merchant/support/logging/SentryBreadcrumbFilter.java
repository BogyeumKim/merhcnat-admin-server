package com.korpay.merchant.support.logging;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.SentryOptions;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Sentry 이벤트에 함께 실리는 breadcrumb(INFO 이상 로그 줄 등)에서 개인정보가 찍히는 로거를 뺀다.
 * <ul>
 *   <li>{@code AUTH_AUDIT}: 마스킹 아이디·접속 IP·기기 해시</li>
 *   <li>Logbook({@code org.zalando.logbook}): 요청·응답 본문과 원격 IP(지금은 TRACE 라 기준 밖이지만 레벨을 올려도 막는다)</li>
 *   <li>로컬 OTP 발송기({@code LoggingOtpSender}): 인증번호와 마스킹 연락처</li>
 * </ul>
 * 그 밖의 앱 INFO·WARN 로그는 오류 코드·경로·건수만 쓴다(아이디·IP·연락처 없음). 새 로그에 개인정보를 쓰면 여기에 로거를 더한다.
 * HTTP breadcrumb 은 쿼리스트링 없는 경로(getRequestURI)라 그대로 둔다.
 */
@Component
public class SentryBreadcrumbFilter implements SentryOptions.BeforeBreadcrumbCallback {

	private static final List<String> EXCLUDED_LOGGERS = List.of(
			"AUTH_AUDIT",
			"org.zalando.logbook",
			"com.korpay.merchant.auth.infrastructure.otp.LoggingOtpSender");

	@Override
	public @Nullable Breadcrumb execute(Breadcrumb breadcrumb, Hint hint) {
		String category = breadcrumb.getCategory();
		if (category != null && EXCLUDED_LOGGERS.stream().anyMatch(category::startsWith)) {
			return null;
		}
		return breadcrumb;
	}
}
