package com.korpay.merchant.notice.domain.model;

import com.korpay.merchant.support.exception.BusinessException;
import com.korpay.merchant.support.exception.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 공지 목록 keyset 커서: 마지막으로 받은 공지의 (createdAt, id). 정렬이 createdAt desc, id desc 라
 * 다음 페이지는 이 위치보다 "오래된" 공지다. 앱에는 불투명 문자열(base64url)로만 내보낸다(알림함 NotificationCursor 와 같은 형식).
 */
@Getter
@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
public class NoticeCursor {

	private static final char SEPARATOR = '|';

	private final LocalDateTime createdAt;

	private final long id;

	/** 앱이 보낸 커서를 해석한다. 깨진 값이면 400 INVALID_INPUT */
	public static NoticeCursor decode(String value) {
		try {
			String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
			int at = raw.indexOf(SEPARATOR);
			LocalDateTime createdAt = LocalDateTime.parse(raw.substring(0, at));
			long id = Long.parseLong(raw.substring(at + 1));
			return of(createdAt, id);
		} catch (IllegalArgumentException | DateTimeParseException | IndexOutOfBoundsException _) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT);
		}
	}

	public String encode() {
		String raw = "%s%c%d".formatted(createdAt, SEPARATOR, id);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
	}
}
