package com.app.demo.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** 본인 확인(step-up) 저장소 포트 (구현: Redis). 모든 값은 로그인 세션(Access-Token jti)에 묶인다. */
public interface StepUpStore {

	/** 진행 중인 본인 확인을 저장(덮어씀) */
	void save(String sessionJti, StepUpSession session, Duration ttl);

	Optional<StepUpSession> find(String sessionJti);

	void delete(String sessionJti);

	/**
	 * 이 세션의 인증번호 발송 횟수를 원자적으로 +1 하고 새 값을 돌려준다. 횟수는 세션(토큰) 만료까지 유지돼
	 * 본인 확인을 다시 시작해도 줄지 않는다.
	 */
	long incrementSends(String sessionJti, Instant sessionExpiresAt);

	/** 본인 확인 성공 표시(용도별) */
	void markVerified(String sessionJti, StepUpPurpose purpose, Duration ttl);

	/** 성공 표시를 꺼내면서 지운다(원자적, 한 번만 성공). 없거나 만료·다른 용도면 false */
	boolean consumeVerified(String sessionJti, StepUpPurpose purpose);
}
