package com.korpay.merchant.support.exception;

import com.korpay.merchant.support.api.ErrorData;
import com.korpay.merchant.support.api.ErrorDetail;
import com.korpay.merchant.support.api.ErrorResponse;
import com.korpay.merchant.support.security.AuthAuditContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 컨트롤러 안의 모든 예외 → 실패 응답 {@link ErrorResponse}(Problem Details 모양: type·title·status·detail·code·data) 단일 지점.
 * Spring MVC 표준 예외(404·405·415·형식 오류 등)도 같은 형식으로 바꾼다. 필터 단계 실패는 SecurityErrorHandler 담당.
 * 로그: 4xx 는 WARN 한 줄, 5xx 는 ERROR + 스택트레이스(경로는 {@link LogSafe} 로 정리).
 * Content-Type 은 항상 JSON(Accept 가 JSON 이 아니어도 — 아니면 오류 응답을 못 써 status 가 바뀐다).
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	/** 도메인/인증 오류: ErrorCode 의 status·code·message 그대로 응답한다. */
	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e, HttpServletRequest request) {
		ErrorCode errorCode = e.getErrorCode();
		log.warn("[{}] {} - {}", errorCode.getCode(), LogSafe.target(request), errorCode.getMessage());
		return respond(errorCode, e.getData());
	}

	/** 메서드 보안 등 컨트롤러 안에서 발생한 인가 실패 → 403 */
	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e, HttpServletRequest request) {
		log.warn("[{}] {}", CommonErrorCode.FORBIDDEN.getCode(), LogSafe.target(request));
		return respond(CommonErrorCode.FORBIDDEN, null);
	}

	/**
	 * 서비스 안 Redis 장애(세션·챌린지·nonce·본인 확인 저장소) → 503 SESSION_STORE_UNAVAILABLE. JWT 필터의 fail-closed 와 같은 코드·로그.
	 * DB 오류(그 밖의 DataAccessException)는 500 그대로다.
	 */
	@ExceptionHandler({RedisConnectionFailureException.class, RedisSystemException.class})
	public ResponseEntity<ErrorResponse> handleRedisUnavailable(DataAccessException e, HttpServletRequest request) {
		log.error("[{}] {} - {}", CommonErrorCode.SESSION_STORE_UNAVAILABLE.getCode(), LogSafe.target(request), e.getClass().getSimpleName());
		return respond(CommonErrorCode.SESSION_STORE_UNAVAILABLE, null);
	}

	/** 예상하지 못한 오류 → 500. 내부 내용은 응답에 노출하지 않고 로그로만 남긴다. */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(Exception e, HttpServletRequest request) {
		log.error("[{}] {}", CommonErrorCode.INTERNAL_ERROR.getCode(), LogSafe.target(request), e);
		return respond(CommonErrorCode.INTERNAL_ERROR, null);
	}

	/** 요청 본문({@code @Valid @RequestBody}) 검증 실패 → 400 + 필드별 사유 */
	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		List<ErrorData.FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
				.map(f -> ErrorData.FieldError.with()
						.field(f.getField())
						.reason(reason(f))
						.create())
				.toList();
		return toResponse(ex, CommonErrorCode.INVALID_INPUT, ErrorData.fieldErrors(errors), HttpHeaders.EMPTY, request);
	}

	/** 메서드 파라미터({@code @PathVariable}, {@code @RequestParam} 등) 검증 실패 → 400 + 필드별 사유 */
	@Override
	protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<ErrorData.FieldError> errors = ex.getParameterValidationResults().stream()
				.flatMap(r -> r.getResolvableErrors().stream()
						.map(err -> ErrorData.FieldError.with()
								.field(String.valueOf(r.getMethodParameter().getParameterName()))
								.reason(reason(err))
								.create()))
				.toList();
		return toResponse(ex, CommonErrorCode.INVALID_INPUT, ErrorData.fieldErrors(errors), HttpHeaders.EMPTY, request);
	}

	/** JSON 문법 오류·타입이 맞지 않는 본문·빈 본문 → 400. 본문이 크기 상한을 넘겨 읽기가 중단된 경우 → 413 */
	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		ErrorCode errorCode = hasCause(ex, PayloadTooLargeException.class)
				? CommonErrorCode.PAYLOAD_TOO_LARGE
				: CommonErrorCode.MALFORMED_REQUEST;
		return toResponse(ex, errorCode, null, HttpHeaders.EMPTY, request);
	}

	/** 그 밖의 Spring MVC 표준 예외: HTTP status 로 ErrorCode 를 고르고, 표준 헤더(405 Allow 등)는 그대로 둔다 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		return toResponse(ex, CommonErrorCode.fromStatus(statusCode.value()), null, headers, request);
	}

	/** Spring MVC 예외용: 로그 + ErrorResponse. 반환 타입 Object 는 부모 시그니처 때문(본문은 항상 ErrorResponse) */
	private static ResponseEntity<Object> toResponse(Exception ex, ErrorCode errorCode, @Nullable ErrorDetail data, HttpHeaders headers,
			WebRequest request) {
		String target = request instanceof ServletWebRequest web
				? LogSafe.target(web.getRequest())
				: LogSafe.clean(request.getDescription(false));
		if (errorCode.getStatus().is5xxServerError()) {
			log.error("[{}] {}", errorCode.getCode(), target, ex);
		} else {
			log.warn("[{}] {} - {}", errorCode.getCode(), target, ex.getClass().getSimpleName());
		}
		AuthAuditContext.result(errorCode.getCode());
		return ResponseEntity.status(errorCode.getStatus()).headers(headers).contentType(MediaType.APPLICATION_PROBLEM_JSON)
				.body(ErrorResponse.of(errorCode, data));
	}

	private static ResponseEntity<ErrorResponse> respond(ErrorCode errorCode, @Nullable ErrorDetail data) {
		AuthAuditContext.result(errorCode.getCode()); // 인증 경로면 감사 로그에 결과 code 로 남는다
		return ResponseEntity.status(errorCode.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
				.body(ErrorResponse.of(errorCode, data));
	}

	private static <T extends Throwable> boolean hasCause(Throwable ex, Class<T> type) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (type.isInstance(t)) {
				return true;
			}
		}
		return false;
	}

	private static String reason(MessageSourceResolvable error) {
		return Objects.requireNonNullElse(error.getDefaultMessage(), "invalid");
	}
}
