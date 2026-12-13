package com.korpay.merchant.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UserRoleTest {

	@Test
	@DisplayName("user_type 코드 → 역할 (0·1·2·3·4·5·9)")
	void knownCodes() {
		assertThat(UserRole.fromCode(0)).contains(UserRole.CO_NO);
		assertThat(UserRole.fromCode(1)).contains(UserRole.MID);
		assertThat(UserRole.fromCode(2)).contains(UserRole.GID);
		assertThat(UserRole.fromCode(3)).contains(UserRole.L3_VID);
		assertThat(UserRole.fromCode(4)).contains(UserRole.L2_VID);
		assertThat(UserRole.fromCode(5)).contains(UserRole.L1_VID);
		assertThat(UserRole.fromCode(9)).contains(UserRole.VGRP);
	}

	@Test
	@DisplayName("사용 중지(10)·정의되지 않은 값·NULL 은 역할 없음")
	void noRole() {
		assertThat(UserRole.fromCode(10)).isEmpty();
		assertThat(UserRole.fromCode(6)).isEmpty();
		assertThat(UserRole.fromCode(-1)).isEmpty();
		assertThat(UserRole.fromCode(null)).isEmpty();
	}

	@Test
	@DisplayName("권한 이름은 ROLE_ + 영어 이름")
	void authority() {
		assertThat(UserRole.MID.authority()).isEqualTo("ROLE_MID");
		assertThat(UserRole.allNames()).containsExactly("CO_NO", "MID", "GID", "L3_VID", "L2_VID", "L1_VID", "VGRP");
	}
}
