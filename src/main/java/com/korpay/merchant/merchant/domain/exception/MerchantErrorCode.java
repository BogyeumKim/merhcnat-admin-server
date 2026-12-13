package com.korpay.merchant.merchant.domain.exception;

import com.korpay.merchant.support.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 가맹점 오류. 모두 400(화면 오류)이고 구체적인 화면은 code 로 분기한다. */
@Getter
@RequiredArgsConstructor
public enum MerchantErrorCode implements ErrorCode {

	/** 범위 안에 가맹점이 없다(없는 가맹점과 범위 밖 가맹점을 구분하지 않는다) */
	MERCHANT_NOT_FOUND(HttpStatus.BAD_REQUEST, "MERCHANT_NOT_FOUND", "가맹점 정보를 찾을 수 없습니다."),
	/** 기능 상태가 available 이 아니다(요청 제출 시 다시 검증) */
	MERCHANT_FEATURE_UNAVAILABLE(HttpStatus.BAD_REQUEST, "MERCHANT_FEATURE_UNAVAILABLE", "이 가맹점은 해당 기능을 사용할 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
