package com.korpay.merchant.notice.domain.exception;

import com.korpay.merchant.support.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 공지 오류. 400(화면 오류) */
@Getter
@RequiredArgsConstructor
public enum NoticeErrorCode implements ErrorCode {

	/** 없는 공지·비활성·노출 기간 밖·모르는 종류(구분하지 않는다) */
	NOTICE_NOT_FOUND(HttpStatus.BAD_REQUEST, "NOTICE_NOT_FOUND", "공지를 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
