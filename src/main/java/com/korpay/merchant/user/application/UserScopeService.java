package com.korpay.merchant.user.application;

import com.korpay.merchant.user.domain.model.UserScopeIds;
import com.korpay.merchant.user.domain.repository.UserRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 다른 맥락(가맹점 범위 조건)이 사용자의 데이터 범위 값을 읽는 입구. 토큰이 아니라 DB 에서 읽어 변경이 바로 반영된다. */
@Service
@RequiredArgsConstructor
public class UserScopeService {

	private final UserRepository users;

	/** 사용자 종류와 범위 ID. 사용자가 없으면 empty */
	public Optional<UserScopeIds> scopeIdsOf(String userId) {
		return users.findScopeIds(userId);
	}
}
