package com.korpay.merchant.user.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 사용자의 데이터 범위 값(user.user_type 과 범위 ID 컬럼). 어느 ID 를 쓸지는 가맹점 맥락의 범위 조건이 정한다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserScopeIds {

	/** 사용자 종류 코드(user.user_type) */
	private final @Nullable Integer userType;

	/** 가맹점 계정의 merchant_id */
	private final @Nullable String mid;

	/** 그룹 계정의 gid */
	private final @Nullable String gid;

	/** 대리점 계정의 vid(L3·L2·L1), 대리점 그룹 계정의 group_id */
	private final @Nullable String vid;

	/** 사업자 계정의 사업자번호 */
	private final @Nullable String cono;
}
