package com.korpay.merchant.auth.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.auth.infrastructure.redis.SessionStore;
import com.korpay.merchant.auth.domain.model.ActiveSession;
import com.korpay.merchant.auth.domain.model.Session;
import com.korpay.merchant.auth.domain.model.SessionCheck;
import io.lettuce.core.cluster.SlotHash;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 로컬 Redis 로 세션 저장소와 목록 인덱스({auth:session}:active)가 함께 움직이는지 확인한다(테스트 전용 userId, 끝나면 삭제). */
@ActiveProfiles("local") // Redis 접속 정보는 application-local.yaml 에 있다
@SpringBootTest
class SessionStoreTest {

	private static final String INDEX = "{auth:session}:active";
	private static final String USER_A = "zz_session_idx_test_a";
	private static final String USER_B = "zz_session_idx_test_b";
	private static final Duration TTL = Duration.ofMinutes(15);

	@Autowired
	SessionStore store;

	@Autowired
	StringRedisTemplate redis;

	@BeforeEach
	@AfterEach
	void cleanUp() {
		for (String userId : List.of(USER_A, USER_B)) {
			redis.delete("{auth:session}:" + userId);
			redis.opsForZSet().remove(INDEX, userId);
		}
	}

	@Test
	@DisplayName("Redis Cluster: 세션 키와 목록 키는 해시 태그가 같아 같은 슬롯이다(Lua·MGET 다중 키 조건)")
	void sessionAndIndexKeysShareSlot() {
		int indexSlot = SlotHash.getSlot(INDEX);
		assertThat(SlotHash.getSlot("{auth:session}:" + USER_A)).isEqualTo(indexSlot);
		assertThat(SlotHash.getSlot("{auth:session}:" + USER_B)).isEqualTo(indexSlot);
	}

	@Test
	@DisplayName("저장하면 목록에 무활동 만료 시각으로 올라가고, 확인(연장)하면 만료 시각이 늦춰진다")
	void saveAndExtendUpdateIndex() {
		store.save(USER_A, session("jti-1"), Duration.ofMinutes(1));
		Double saved = redis.opsForZSet().score(INDEX, USER_A);

		SessionCheck check = store.checkAndExtend(USER_A, "jti-1", TTL);

		assertThat(saved).isNotNull();
		assertThat(check).isEqualTo(SessionCheck.CURRENT);
		assertThat(redis.opsForZSet().score(INDEX, USER_A)).isGreaterThan(saved);
	}

	@Test
	@DisplayName("교체된 옛 토큰으로 확인하면 REPLACED 이고 목록의 만료 시각은 그대로다")
	void replacedTokenDoesNotExtend() {
		store.save(USER_A, session("jti-new"), Duration.ofMinutes(1));
		Double before = redis.opsForZSet().score(INDEX, USER_A);

		SessionCheck check = store.checkAndExtend(USER_A, "jti-old", TTL);

		assertThat(check).isEqualTo(SessionCheck.REPLACED);
		assertThat(redis.opsForZSet().score(INDEX, USER_A)).isEqualTo(before);
	}

	@Test
	@DisplayName("세션 키가 사라졌으면 MISSING 이고 목록에 남은 흔적도 지운다")
	void missingSessionCleansIndex() {
		redis.opsForZSet().add(INDEX, USER_A, (double) Instant.now().plusSeconds(600).toEpochMilli());

		SessionCheck check = store.checkAndExtend(USER_A, "jti-1", TTL);

		assertThat(check).isEqualTo(SessionCheck.MISSING);
		assertThat(redis.opsForZSet().score(INDEX, USER_A)).isNull();
	}

	@Test
	@DisplayName("삭제(강제 로그아웃)하면 세션 키와 목록 원소가 함께 사라진다")
	void deleteRemovesFromIndex() {
		store.save(USER_A, session("jti-1"), TTL);

		store.delete(USER_A);

		assertThat(redis.hasKey("{auth:session}:" + USER_A)).isFalse();
		assertThat(redis.opsForZSet().score(INDEX, USER_A)).isNull();
	}

	@Test
	@DisplayName("목록 조회는 만료 시각이 지난 원소를 정리하고, 살아 있는 세션을 상세 정보와 함께 돌려준다")
	void activeSessionsPrunesExpired() {
		store.save(USER_A, session("jti-a"), TTL);
		redis.opsForZSet().add(INDEX, USER_B, (double) Instant.now().minusSeconds(60).toEpochMilli()); // 이미 만료된 흔적

		List<ActiveSession> sessions = store.activeSessions(0, 1000);

		assertThat(sessions).extracting(ActiveSession::getUserId).contains(USER_A).doesNotContain(USER_B);
		assertThat(redis.opsForZSet().score(INDEX, USER_B)).isNull();
		ActiveSession a = sessions.stream().filter(s -> s.getUserId().equals(USER_A)).findFirst().orElseThrow();
		assertThat(a.getDeviceIdHash()).isEqualTo("device-hash");
		assertThat(a.getIdleExpiresAt()).isAfter(Instant.now());
		assertThat(store.countActive()).isGreaterThanOrEqualTo(1);
	}

	private static Session session(String jti) {
		return Session.with().jti(jti).deviceIdHash("device-hash").issuedAt(Instant.now()).create();
	}
}
