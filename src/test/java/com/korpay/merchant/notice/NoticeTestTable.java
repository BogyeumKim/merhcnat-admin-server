package com.korpay.merchant.notice;

import java.time.LocalDateTime;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 공지 DB 테스트 도구: 로컬 notice 테이블에 category 컬럼이 없으면 ddl_notice.sql 하단 ALTER 와 같은 문장을 적용하고,
 * 테스트 행(제목이 zz_notice_ 로 시작)을 넣고 지운다. 기존 공지 행은 건드리지 않는다.
 */
@UtilityClass
public class NoticeTestTable {

	public static final String TITLE_PREFIX = "zz_notice_";

	public static void ensure(JdbcTemplate jdbc) {
		Integer columns = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS"
				+ " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notice' AND COLUMN_NAME = 'category'", Integer.class);
		if (columns != null && columns == 0) {
			jdbc.execute("ALTER TABLE notice"
					+ " ADD COLUMN category varchar(20) NOT NULL DEFAULT 'general' COMMENT 'general(일반) | installment(카드사 무이자 할부 안내)' AFTER image_alt,"
					+ " ADD INDEX idx_notice_category_latest (category, active, created_at)");
		}
	}

	public static void cleanUp(JdbcTemplate jdbc) {
		jdbc.update("DELETE FROM notice WHERE title LIKE 'zz\\_notice\\_%'");
	}

	/** 사진 없는 공지 한 건. popup=0 이라 팝업 후보는 아니다(팝업 테스트는 popup 인자로) */
	public static long insert(JdbcTemplate jdbc, String title, String category, LocalDateTime createdAt, boolean active,
			@Nullable LocalDateTime startAt, @Nullable LocalDateTime endAt, boolean popup, int priority) {
		jdbc.update("INSERT INTO notice (title, body, category, priority, popup, active, start_at, end_at, created_at)"
				+ " VALUES (?, '테스트 본문입니다.', ?, ?, ?, ?, ?, ?, ?)",
				TITLE_PREFIX + title, category, priority, popup, active, startAt, endAt, createdAt);
		Long id = jdbc.queryForObject("SELECT MAX(id) FROM notice WHERE title = ?", Long.class, TITLE_PREFIX + title);
		return id == null ? 0 : id;
	}

	public static long insert(JdbcTemplate jdbc, String title, String category, LocalDateTime createdAt) {
		return insert(jdbc, title, category, createdAt, true, null, null, false, 0);
	}
}
