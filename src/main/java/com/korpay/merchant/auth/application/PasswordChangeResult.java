package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.AccessToken;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 로그인 상태 비밀번호 변경 결과: 교체된 세션의 새 Access-Token 과 분석 사용자 ID */
@Getter
@AllArgsConstructor(staticName = "of")
public class PasswordChangeResult {

	private final AccessToken accessToken;

	private final String analyticsId;
}
