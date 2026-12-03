package com.app.demo.user.domain;

import java.time.LocalDateTime;
import java.util.Optional;

/** 사용자(user 테이블) 저장소 포트. 구현은 infrastructure 에 있다. */
public interface UserRepository {

	Optional<User> findById(String userId);

	/** 데이터 범위 값(사용자 종류 + 범위 ID). 요청마다 읽어 변경이 바로 반영된다 */
	Optional<UserScopeIds> findScopeIds(String userId);

	/**
	 * 비밀 값(비밀번호·OTP) 비교 1회를 원자적으로 예약한다: 오류 횟수가 max 미만일 때만 +1 한다.
	 * 동시 요청이 몰려도 예약에 성공한 요청만 비교하므로 비교 횟수는 max 를 넘지 않는다.
	 *
	 * @return 예약에 성공하면 true, 이미 한도에 도달했으면 false
	 */
	boolean reserveAttempt(String userId, int max);

	/** 비교에 성공한 시도의 예약을 되돌린다(0 미만으로 내려가지 않음). */
	void refundAttempt(String userId);

	/** 현재 오류 횟수 (계정이 없으면 0) */
	int failCount(String userId);

	/**
	 * 인증 성공 뒤 오류 횟수 초기화. 그 사이 다른 요청으로 한도(max)에 도달해 잠겼으면 그대로 둔다(조건부 UPDATE 한 문장,
	 * 동시에 일어난 잠금을 풀지 않는다).
	 *
	 * @return 초기화했으면 true, 이미 잠겨 있으면(또는 행이 없으면) false
	 */
	boolean resetFailCount(String userId, int max);

	/**
	 * 비밀번호 변경: old_password1~3 을 한 칸씩 밀고 현재 값을 old_password1 에 넣은 뒤 새 값({@link PasswordHash})·변경 시각을 저장하고
	 * 임시비밀번호 표시와 오류 횟수를 0 으로 만든다 (UPDATE 한 문장).
	 */
	void changePassword(String userId, String newPassword, LocalDateTime now);
}
