package com.korpay.merchant.auth.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.user.domain.model.UseType;
import com.korpay.merchant.user.domain.model.User;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AccountPolicyTest {

	@Test
	@DisplayName("이용 상태가 NULL 이거나 코드표에 없으면 LOGIN_NOT_ALLOWED 로 막는다")
	void rejectsUnknownUseType() {
		assertThat(AccountPolicy.checkUsable(user(UseType.fromCode(null)))).contains(AuthErrorCode.LOGIN_NOT_ALLOWED);
		assertThat(AccountPolicy.checkUsable(user(UseType.fromCode(7)))).contains(AuthErrorCode.LOGIN_NOT_ALLOWED);
		assertThat(AccountPolicy.checkUsable(user(UseType.ACTIVE))).isEmpty();
	}

	@Test
	@DisplayName("업무 역할이 없는 계정(user_type 10·미정의·NULL)은 사용 중이어도 LOGIN_NOT_ALLOWED 로 막는다")
	void rejectsUserWithoutRole() {
		assertThat(AccountPolicy.checkUsable(user(UseType.ACTIVE, 10))).contains(AuthErrorCode.LOGIN_NOT_ALLOWED);
		assertThat(AccountPolicy.checkUsable(user(UseType.ACTIVE, 6))).contains(AuthErrorCode.LOGIN_NOT_ALLOWED);
		assertThat(AccountPolicy.checkUsable(user(UseType.ACTIVE, null))).contains(AuthErrorCode.LOGIN_NOT_ALLOWED);
		for (int code : new int[] {0, 1, 2, 3, 4, 5, 9}) {
			assertThat(AccountPolicy.checkUsable(user(UseType.ACTIVE, code))).isEmpty();
		}
	}

	@Test
	@DisplayName("삭제·정지 판정이 역할 판정보다 먼저다")
	void deletedAndSuspendedComeFirst() {
		assertThat(AccountPolicy.checkUsable(user(UseType.DELETED, 10))).contains(AuthErrorCode.INVALID_CREDENTIALS);
		assertThat(AccountPolicy.checkUsable(user(UseType.SUSPENDED, 10))).contains(AuthErrorCode.ACCOUNT_SUSPENDED);
	}

	private static User user(UseType useType) {
		return user(useType, 1);
	}

	private static User user(UseType useType, @Nullable Integer userType) {
		return User.with().userId("testuser01").oldPasswords(List.of()).useType(useType).userType(userType).create();
	}
}
