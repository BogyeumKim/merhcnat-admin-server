package com.korpay.merchant.support.security;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * 업무 역할. DB 의 사용자 종류 코드(user.user_type = 기존 MMS 의 TBSI_USR.USR_TYPE)를 영어 이름으로 부른다.
 * 인증 객체 권한은 {@code ROLE_<이름>} 이고, 컨트롤러에서는 {@code @PreAuthorize("hasAnyRole('CO_NO', 'MID')")} 처럼 쓴다.
 * <table>
 *   <caption>user_type 코드 ↔ 역할</caption>
 *   <tr><th>코드</th><th>역할</th><th>사용자</th></tr>
 *   <tr><td>0</td><td>CO_NO</td><td>사업자</td></tr>
 *   <tr><td>1</td><td>MID</td><td>가맹점</td></tr>
 *   <tr><td>2</td><td>GID</td><td>그룹</td></tr>
 *   <tr><td>3</td><td>L3_VID</td><td>3차 대리점</td></tr>
 *   <tr><td>4</td><td>L2_VID</td><td>2차 대리점</td></tr>
 *   <tr><td>5</td><td>L1_VID</td><td>1차 대리점</td></tr>
 *   <tr><td>9</td><td>VGRP</td><td>대리점 그룹</td></tr>
 *   <tr><td>10·그 밖·NULL</td><td>(없음)</td><td>사용 중지·미정의 → 업무 API 전부 403</td></tr>
 * </table>
 */
@Getter
@RequiredArgsConstructor
public enum UserRole {
	CO_NO(0),
	MID(1),
	GID(2),
	L3_VID(3),
	L2_VID(4),
	L1_VID(5),
	VGRP(9);

	private static final String ROLE_PREFIX = "ROLE_";

	private final int code;

	/** user_type 코드 → 역할. 10(사용 중지)·정의되지 않은 값·NULL 은 역할 없음(empty) */
	public static Optional<UserRole> fromCode(@Nullable Integer code) {
		if (code == null) {
			return Optional.empty();
		}
		return Arrays.stream(values()).filter(role -> role.code == code).findFirst();
	}

	/** Spring Security 권한 이름(ex. ROLE_MID) */
	public String authority() {
		return ROLE_PREFIX + name();
	}

	/** 업무 API 를 쓸 수 있는 모든 역할 이름(hasAnyRole 용) */
	public static String[] allNames() {
		return Arrays.stream(values()).map(UserRole::name).toArray(String[]::new);
	}
}
