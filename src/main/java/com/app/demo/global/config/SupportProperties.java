package com.app.demo.global.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 고객 지원 안내 설정 (prefix: app.support). 앱·웹이 상담 버튼 주소를 하드코딩하지 않도록 서버가 내려준다.
 * 값이 없거나 형식이 틀리면 서버가 기동되지 않는다.
 *
 * @param kakaoChannelUrl 카카오톡 채널 상담 주소(공개 주소, https://pf.kakao.com/ 으로 시작)
 */
@Validated
@ConfigurationProperties(prefix = "app.support")
public record SupportProperties(
		@NotBlank @Pattern(regexp = "https://pf\\.kakao\\.com/\\S+") String kakaoChannelUrl) {
}
