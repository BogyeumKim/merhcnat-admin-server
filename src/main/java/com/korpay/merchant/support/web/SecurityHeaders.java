package com.korpay.merchant.support.web;

import jakarta.servlet.http.HttpServletResponse;
import lombok.experimental.UtilityClass;

/**
 * Spring Security 보다 앞에서 직접 쓰는 오류 응답(405 메서드 필터·413 본문 상한·방화벽 400·Tomcat 밸브)에도
 * Spring Security 기본 보안 헤더와 같은 값을 붙인다. setHeader 라 Security 가 이미 붙인 응답에서도 중복되지 않는다.
 * HSTS 는 HTTPS 응답 어디서든 한 번 받으면 브라우저가 기억하므로 여기서는 붙이지 않는다(성공·인증 응답과 앞단 프록시가 붙인다).
 */
@UtilityClass
public class SecurityHeaders {

	public static void apply(HttpServletResponse response) {
		response.setHeader("X-Content-Type-Options", "nosniff");
		response.setHeader("X-Frame-Options", "DENY");
		response.setHeader("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate");
		response.setHeader("Pragma", "no-cache");
		response.setHeader("Expires", "0");
	}
}
