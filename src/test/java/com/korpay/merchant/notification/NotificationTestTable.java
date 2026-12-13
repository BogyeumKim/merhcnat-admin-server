package com.korpay.merchant.notification;

import java.time.LocalDateTime;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/** 알림함 DB 테스트 도구: 로컬 DB 에 notification 테이블을 만들고(없을 때만) 테스트 행을 넣고 지운다. 사용자 ID 는 zz_notif_ 로 시작한다 */
@UtilityClass
public class NotificationTestTable {

	public static final String USER_PREFIX = "zz_notif_";

	public static void ensure(JdbcTemplate jdbc) {
		new ResourceDatabasePopulator(new ClassPathResource("db/ddl_notification.sql")).execute(jdbc.getDataSource());
	}

	public static void cleanUp(JdbcTemplate jdbc) {
		jdbc.update("DELETE FROM notification WHERE user_id LIKE 'zz\\_notif\\_%'");
	}

	public static long insert(JdbcTemplate jdbc, String userId, String category, LocalDateTime createdAt, @Nullable String targetType,
			@Nullable String targetId, @Nullable LocalDateTime readAt) {
		jdbc.update("INSERT INTO notification (user_id, category, title, body, target_type, target_id, read_at, created_at)"
				+ " VALUES (?, ?, '테스트 알림', '테스트 본문입니다.', ?, ?, ?, ?)", userId, category, targetType, targetId, readAt, createdAt);
		Long id = jdbc.queryForObject("SELECT MAX(id) FROM notification WHERE user_id = ?", Long.class, userId);
		return id == null ? 0 : id;
	}

	public static @Nullable LocalDateTime readAt(JdbcTemplate jdbc, long id) {
		return jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", LocalDateTime.class, id);
	}
}
