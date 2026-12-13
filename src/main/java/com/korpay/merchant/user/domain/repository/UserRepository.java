package com.korpay.merchant.user.domain.repository;

import com.korpay.merchant.user.domain.model.PasswordHash;
import com.korpay.merchant.user.domain.model.User;
import com.korpay.merchant.user.domain.model.UserScopeIds;
import java.time.LocalDateTime;
import java.util.Optional;

/** 사용자(user 테이블) 저장소. 오류 횟수는 조건부 UPDATE 한 문장으로 바꿔 동시 요청에도 원자적이다. */
public interface UserRepository {

	Optional<User> findById(String userId);

	/** 데이터 범위 값(사용자 종류 + 범위 ID). 요청마다 읽어 권한 변경이 바로 반영된다 */
	Optional<UserScopeIds> findScopeIds(String userId);

	/**
	 * 비밀 값(비밀번호·OTP·서명) 비교 1회 예약: 오류 횟수가 max 미만일 때만 +1.
	 * 예약한 요청만 비교하므로 동시 요청이 몰려도 비교 횟수가 max 를 넘지 않는다.
	 *
	 * @return 예약했으면 true, 이미 한도면 false
	 */
	boolean reserveAttempt(String userId, int max);

	/** 비교에 성공한 시도의 예약을 되돌린다(0 아래로 내려가지 않음) */
	void refundAttempt(String userId);

	/** 현재 오류 횟수(계정이 없으면 0) */
	int failCount(String userId);

	/**
	 * 인증 성공 뒤 오류 횟수 0. 그 사이 다른 요청으로 잠겼으면(max 도달) 그대로 둔다 — 동시에 일어난 잠금을 풀지 않게.
	 *
	 * @return 초기화했으면 true, 이미 잠겼거나 행이 없으면 false
	 */
	boolean resetFailCount(String userId, int max);

	/**
	 * 비밀번호 변경(UPDATE 한 문장): 이전 비밀번호 칸을 한 칸씩 밀고 새 해시({@link PasswordHash})·변경 시각 저장,
	 * 임시비밀번호 표시와 오류 횟수는 0.
	 */
	void changePassword(String userId, String newPassword, LocalDateTime now);
}
