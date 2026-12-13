package com.korpay.merchant.auth.infrastructure.persistence;

import com.korpay.merchant.auth.infrastructure.integrity.AppAttestKey;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** device_attest_key SQL: 저장·재등록 덮어쓰기, 카운터는 클 때만 오른다(재전송 차단). 로컬 DB 실제 실행(테이블이 없으면 DDL 적용) */
@ActiveProfiles("local")
@SpringBootTest
class AppAttestKeyStoreTest {

	private static final String KEY_ID = "zz_attest_test_key";

	@Autowired
	AppAttestKeyStore keys;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	Clock clock;

	private LocalDateTime now;

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		new ResourceDatabasePopulator(new ClassPathResource("db/ddl_device_attest_key.sql")).execute(jdbc.getDataSource());
		cleanUp();
	}

	@AfterEach
	void cleanUp() {
		jdbc.update("DELETE FROM device_attest_key WHERE key_id = ?", KEY_ID);
	}

	@Test
	@DisplayName("저장한 키를 읽고, 같은 키 ID 재등록은 기기·공개키를 바꾸고 카운터를 0 으로 되돌린다")
	void saveAndReattest() {
		keys.save(KEY_ID, "a".repeat(64), new byte[] {1, 2, 3}, "PRODUCTION", now);
		keys.advanceCounter(KEY_ID, 5, now);

		keys.save(KEY_ID, "b".repeat(64), new byte[] {4, 5}, "PRODUCTION", now);

		AppAttestKey key = keys.find(KEY_ID).orElseThrow();
		assertThat(key.getDeviceIdHash()).isEqualTo("b".repeat(64));
		assertThat(key.getCredentialData()).containsExactly(4, 5);
		assertThat(key.getSignCount()).isZero();
	}

	@Test
	@DisplayName("카운터는 저장된 값보다 클 때만 오른다: 같은 값·작은 값(재전송)은 false")
	void counterOnlyIncreases() {
		keys.save(KEY_ID, "a".repeat(64), new byte[] {1}, "DEVELOPMENT", now);

		assertThat(keys.advanceCounter(KEY_ID, 1, now)).isTrue();
		assertThat(keys.advanceCounter(KEY_ID, 1, now)).isFalse();
		assertThat(keys.advanceCounter(KEY_ID, 0, now)).isFalse();
		assertThat(keys.advanceCounter(KEY_ID, 7, now)).isTrue();
		assertThat(keys.find(KEY_ID).orElseThrow().getSignCount()).isEqualTo(7);
		assertThat(keys.find("zz_attest_missing")).isEmpty();
	}
}
