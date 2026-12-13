package com.korpay.merchant.support.api;

import com.korpay.merchant.support.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;

/**
 * 실패 응답 본문(RFC 9457 Problem Details 모양, Content-Type application/problem+json). HTTP 상태는 {@link ErrorCode} 가 정하고,
 * 앱·웹은 status → {@code code} 로 분기한다(detail 은 표시용). 성공 응답은 각 API 의 DTO 를 그대로 쓴다.
 */
@JsonPropertyOrder({"type", "title", "status", "detail", "code", "data"})
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ErrorResponse {

	/** 오류 종류 문서 URI. 문서가 없으므로 RFC 9457 기본값(= status 의 뜻 그대로) */
	private static final String DEFAULT_TYPE = "about:blank";

	private final String type;

	/** HTTP 상태 이름(예: Bad Request). 화면 표시용이 아니다 */
	private final String title;

	/** HTTP 상태 코드(응답 status 와 같다) */
	private final int status;

	/** 사람이 읽는 문구(ErrorCode 의 고정 문구) */
	private final String detail;

	/** 앱·웹이 분기하는 기계용 코드(확장 멤버) */
	private final String code;

	/** 오류 부가 정보(남은 횟수·점검 시각 등, 확장 멤버). 없으면 응답에서 빠진다 */
	private final @Nullable ErrorDetail data;

	public static ErrorResponse of(ErrorCode errorCode) {
		return of(errorCode, errorCode.getMessage(), null);
	}

	public static ErrorResponse of(ErrorCode errorCode, @Nullable ErrorDetail data) {
		return of(errorCode, errorCode.getMessage(), data);
	}

	/** 상황별 문구를 쓸 때 */
	public static ErrorResponse of(ErrorCode errorCode, String detail, @Nullable ErrorDetail data) {
		return of(errorCode, errorCode.getStatus().value(), detail, data);
	}

	/** 실제 HTTP 상태가 ErrorCode 의 상태와 다를 수 있는 곳(Tomcat 밸브: 408·505 등)에서 응답 status 를 그대로 싣는다 */
	public static ErrorResponse of(ErrorCode errorCode, int status) {
		return of(errorCode, status, errorCode.getMessage(), null);
	}

	private static ErrorResponse of(ErrorCode errorCode, int status, String detail, @Nullable ErrorDetail data) {
		HttpStatus resolved = HttpStatus.resolve(status);
		String title = resolved != null ? resolved.getReasonPhrase() : "Error";
		return new ErrorResponse(DEFAULT_TYPE, title, status, detail, errorCode.getCode(), data);
	}
}
