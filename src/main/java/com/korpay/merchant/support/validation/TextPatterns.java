package com.korpay.merchant.support.validation;

import lombok.experimental.UtilityClass;

/**
 * 요청 DTO 의 {@code @Pattern(regexp = ...)} 에 쓰는 정규식 상수(어노테이션 값이라 컴파일 시점 상수여야 한다).
 */
@UtilityClass
public class TextPatterns {

	/**
	 * 고객에게 그대로 전달되는 자유 입력 문구(상품명·고객 이름 등). 다음이 있으면 거절한다(지우지 않는다 — 보낸 사람이 고치게).
	 * <ul>
	 *   <li>제어문자(Cc)·보이지 않는 서식 문자(Cf: 폭 없는 공백·방향 바꾸기 등)·줄/문단 구분(Zl·Zp)</li>
	 *   <li>URL 모양: 스킴(://), www., 흔한 최상위 도메인으로 끝나는 도메인(abc.com, abc.co.kr, bit.ly 등).
	 *   전각 점(．)·고리점(。)으로 우회한 경우도 같은 점으로 본다.</li>
	 * </ul>
	 */
	public static final String PLAIN_TEXT = "^(?!.*(?i:[a-z][a-z0-9+.-]*://|www[.．。]"
			+ "|[a-z0-9-]+[.．。](?:com|net|org|kr|co|io|me|ly|gl|to|app|xyz|shop|link|site|info|biz|kakao|page|so)(?![a-z0-9])))"
			+ "[^\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]*$";

	/** 휴대전화 번호(숫자만): 010 + 8자리, 011·016~019 + 7~8자리 */
	public static final String MOBILE_PHONE = "^(?:010\\d{8}|01[16789]\\d{7,8})$";
}
