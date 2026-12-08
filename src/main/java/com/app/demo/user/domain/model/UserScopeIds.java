package com.app.demo.user.domain.model;

import org.jspecify.annotations.Nullable;

/**
 * 사용자의 데이터 범위 값(user.user_type 과 범위 ID 컬럼). 어느 ID 를 쓸지는 가맹점 맥락의 범위 조건이 정한다.
 *
 * @param userType 사용자 종류 코드(user.user_type)
 * @param mid      가맹점 계정의 merchant_id
 * @param gid      그룹 계정의 gid
 * @param vid      대리점 계정의 vid(L3·L2·L1), 대리점 그룹 계정의 group_id
 * @param cono     사업자 계정의 사업자번호
 */
public record UserScopeIds(
		@Nullable Integer userType,
		@Nullable String mid,
		@Nullable String gid,
		@Nullable String vid,
		@Nullable String cono) {
}
