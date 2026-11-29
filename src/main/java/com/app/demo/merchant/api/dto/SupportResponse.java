package com.app.demo.merchant.api.dto;

import com.app.demo.global.config.SupportProperties;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 고객 지원 안내(전체메뉴 공통). 상담 주소는 서버 설정(app.support)에서 온다 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class SupportResponse {

	/** 카카오톡 채널 상담 주소 */
	private final String kakaoChannelUrl;

	public static SupportResponse from(SupportProperties support) {
		return SupportResponse.with()
				.kakaoChannelUrl(support.kakaoChannelUrl())
				.create();
	}
}
