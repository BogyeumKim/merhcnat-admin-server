package com.korpay.merchant.support.api;

/**
 * 실패 응답({@link ErrorResponse})의 data 타입(ErrorData·점검 시각·필수 버전 등이 구현).
 * 구현이 여러 패키지에 있어 sealed 로 닫지 않는다(이름 없는 모듈의 sealed 는 같은 패키지만 허용).
 */
public interface ErrorDetail {
}
