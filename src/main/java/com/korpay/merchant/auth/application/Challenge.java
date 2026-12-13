package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.ChallengeClaims;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserInfo;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 검증을 마친 챌린지 토큰 컨텍스트: 토큰 클레임 + 최신 사용자/부가정보 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
class Challenge {

	private final ChallengeClaims claims;

	private final User user;

	private final UserInfo info;
}
