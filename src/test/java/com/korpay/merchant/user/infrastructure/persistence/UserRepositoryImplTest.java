package com.korpay.merchant.user.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.repository.UserRepository;
import com.korpay.merchant.user.infrastructure.persistence.entity.UserEntity;
import com.korpay.merchant.user.infrastructure.persistence.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.LocalDateTime;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** 로컬 DB 에 임시 사용자를 만들어 실패 횟수 예약·환불·초기화와 비밀번호 이력 밀기의 실제 SQL 을 확인한다(끝나면 삭제). */
@ActiveProfiles("local") // DB 접속 정보는 application-local.yaml 에 있다
@SpringBootTest
class UserRepositoryImplTest {

	private static final String USER_ID = "zz_user_repo_test";
	private static final int MAX = 5;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 12, 0);

	@Autowired
	UserRepository users;

	@Autowired
	UserMapper userMapper;

	@BeforeEach
	void setUp() {
		userMapper.deleteById(USER_ID);
		UserEntity user = UserEntity.with()
				.userId(USER_ID)
				.loginType(1)
				.create();
		userMapper.insert(user); // password_fail_count 는 NULL 로 시작
	}

	@AfterEach
	void tearDown() {
		userMapper.deleteById(USER_ID);
	}

	private void setFailCount(@Nullable Integer count) { // updateById 는 null 을 건너뛰므로 UPDATE 를 직접 쓴다
		userMapper.update(Wrappers.lambdaUpdate(UserEntity.class)
				.eq(UserEntity::getUserId, USER_ID)
				.set(UserEntity::getPasswordFailCount, count));
	}

	@Test
	@DisplayName("예약은 NULL 을 0 으로 보고 +1, 한도에 닿으면 거절한다")
	void reserveFromNullUntilLimit() {
		for (int i = 1; i <= MAX; i++) {
			assertThat(users.reserveAttempt(USER_ID, MAX)).isTrue();
			assertThat(users.failCount(USER_ID)).isEqualTo(i);
		}
		assertThat(users.reserveAttempt(USER_ID, MAX)).isFalse();
		assertThat(users.failCount(USER_ID)).isEqualTo(MAX);
	}

	@Test
	@DisplayName("환불은 1 이상일 때만 -1 이고, 0·NULL 에서는 음수가 되지 않는다")
	void refundNeverGoesNegative() {
		users.reserveAttempt(USER_ID, MAX);
		users.refundAttempt(USER_ID);
		assertThat(users.failCount(USER_ID)).isZero();

		users.refundAttempt(USER_ID);
		assertThat(users.failCount(USER_ID)).isZero();

		setFailCount(null);
		users.refundAttempt(USER_ID);
		assertThat(userMapper.selectById(USER_ID).getPasswordFailCount()).isNull();
	}

	@Test
	@DisplayName("초기화는 이미 0 이어도 true(조건에 맞은 행 수 기준), 잠긴 계정은 풀지 않고 false")
	void resetFailCountKeepsLock() {
		setFailCount(0);
		assertThat(users.resetFailCount(USER_ID, MAX)).isTrue();

		setFailCount(MAX - 1);
		assertThat(users.resetFailCount(USER_ID, MAX)).isTrue();
		assertThat(users.failCount(USER_ID)).isZero();

		setFailCount(MAX);
		assertThat(users.resetFailCount(USER_ID, MAX)).isFalse();
		assertThat(users.failCount(USER_ID)).isEqualTo(MAX);
	}

	@Test
	@DisplayName("비밀번호 변경은 old3 ← old2 ← old1 ← 현재 순으로 밀고, 임시 표시·실패 횟수를 0 으로 한다")
	void changePasswordShiftsHistory() {
		userMapper.update(null, Wrappers.lambdaUpdate(UserEntity.class).eq(UserEntity::getUserId, USER_ID)
				.set(UserEntity::getPassword, "cur")
				.set(UserEntity::getOldPassword1, "old1")
				.set(UserEntity::getOldPassword2, "old2")
				.set(UserEntity::getOldPassword3, "old3")
				.set(UserEntity::getTmpPassword, 1)
				.set(UserEntity::getPasswordFailCount, 3));

		users.changePassword(USER_ID, "Newpass1!", NOW);

		UserEntity after = userMapper.selectById(USER_ID);
		assertThat(after.getPassword()).isEqualTo(PasswordHash.of("Newpass1!"));
		assertThat(after.getOldPassword1()).isEqualTo("cur");
		assertThat(after.getOldPassword2()).isEqualTo("old1");
		assertThat(after.getOldPassword3()).isEqualTo("old2");
		assertThat(after.getTmpPassword()).isZero();
		assertThat(after.getPasswordFailCount()).isZero();
		assertThat(after.getLastChangePw()).isEqualTo(NOW);
	}
}
