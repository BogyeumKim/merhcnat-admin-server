package com.korpay.merchant.auth.support;

import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/** 사용자가 입력한 인증번호 정리: 붙여넣기·자동 서식으로 섞인 공백(유니코드 공백 포함)과 하이픈을 지운다. 그 밖의 문자는 그대로 둔다(형식 판정은 비교 단계). */
@UtilityClass
public class OtpInput {

	private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{Z}\\-]");

	public static String normalize(String otp) {
		return SEPARATORS.matcher(otp).replaceAll("");
	}
}
