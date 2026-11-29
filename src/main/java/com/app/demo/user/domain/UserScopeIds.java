package com.app.demo.user.domain;

import org.jspecify.annotations.Nullable;

/**
 * 사용자가 볼 수 있는 데이터 범위를 정하는 값(user 테이블의 user_type 과 범위 ID 컬럼).
 * 어느 범위 ID 를 쓰는지는 사용자 종류에 따라 다르다(가맹점 맥락의 범위 조건이 해석한다).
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
