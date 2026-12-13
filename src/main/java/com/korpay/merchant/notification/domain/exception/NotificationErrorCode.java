package com.korpay.merchant.notification.domain.exception;

import com.korpay.merchant.support.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 알림함 오류. 400(화면 오류) */
@Getter
@RequiredArgsConstructor
public enum NotificationErrorCode implements ErrorCode {

	/** 없는 알림·다른 사용자의 알림·보관 기간이 지난 알림(구분하지 않는다) */
	NOTIFICATION_NOT_FOUND(HttpStatus.BAD_REQUEST, "NOTIFICATION_NOT_FOUND", "알림을 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
