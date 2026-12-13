package com.korpay.merchant.notification.infrastructure.persistence;

import static com.korpay.merchant.notification.NotificationTestTable.insert;
import static com.korpay.merchant.notification.NotificationTestTable.readAt;
import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.notification.NotificationTestTable;
import com.korpay.merchant.notification.domain.model.Notification;
import com.korpay.merchant.notification.domain.model.NotificationCategory;
import com.korpay.merchant.notification.domain.model.NotificationCursor;
import com.korpay.merchant.notification.domain.model.NotificationTargetType;
import com.korpay.merchant.notification.domain.repository.NotificationRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 알림함 SQL: keyset 커서 경계(같은 시각), 본인 행만, 보관 기간 경계, 읽음 멱등, upToId 경합, 묶음 삭제. 로컬 DB 실제 실행 */
@ActiveProfiles("local")
@SpringBootTest
class NotificationRepositoryImplTest {

	private static final String ME = NotificationTestTable.USER_PREFIX + "repo_me";
	private static final String OTHER = NotificationTestTable.USER_PREFIX + "repo_other";

	@Autowired
	NotificationRepository notifications;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	Clock clock;

	private LocalDateTime now;
	private LocalDateTime since;

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		since = now.minusDays(90);
		NotificationTestTable.ensure(jdbc);
		NotificationTestTable.cleanUp(jdbc);
	}

	@AfterEach
	void tearDown() {
		NotificationTestTable.cleanUp(jdbc);
	}

	@Test
	@DisplayName("커서로 끝까지 넘기면 같은 시각 알림도 빠짐·중복 없이 최신순(createdAt desc, id desc)")
	void keysetPaging() {
		List<Long> expected = new ArrayList<>();
		LocalDateTime tie = now.minusHours(1);
		for (int i = 0; i < 5; i++) {
			expected.add(insert(jdbc, ME, "payment", tie, null, null, null));
		}
		long newest = insert(jdbc, ME, "notice", now.minusMinutes(1), "notice", "7", null);
		long oldest = insert(jdbc, ME, "security", now.minusDays(2), null, null, null);
		List<Long> order = new ArrayList<>();
		order.add(newest);
		order.addAll(expected.reversed());
		order.add(oldest);

		List<Long> seen = new ArrayList<>();
		NotificationCursor cursor = null;
		for (int guard = 0; guard < 10; guard++) {
			List<Notification> page = notifications.findPage(ME, null, cursor, since, 2);
			page.forEach(n -> seen.add(n.getId()));
			if (page.size() < 2) {
				break;
			}
			cursor = page.getLast().cursor();
		}
		assertThat(seen).containsExactlyElementsOf(order);
	}

	@Test
	@DisplayName("응답 값: 종류·대상·읽음 여부, 코드표에 없는 종류·대상은 빠지거나 생략")
	void mapping() {
		long withTarget = insert(jdbc, ME, "notice", now.minusMinutes(3), "notice", "12", now.minusMinutes(1));
		long unknownTarget = insert(jdbc, ME, "payment", now.minusMinutes(2), "coupon", "1", null);
		insert(jdbc, ME, "marketing", now.minusMinutes(1), null, null, null);

		List<Notification> page = notifications.findPage(ME, null, null, since, 10);

		assertThat(page).extracting(Notification::getId).containsExactly(unknownTarget, withTarget);
		Notification noticeRow = page.get(1);
		assertThat(noticeRow.getCategory()).isEqualTo(NotificationCategory.NOTICE);
		assertThat(noticeRow.isRead()).isTrue();
		assertThat(noticeRow.getTarget()).isNotNull();
		assertThat(noticeRow.getTarget().getType()).isEqualTo(NotificationTargetType.NOTICE);
		assertThat(noticeRow.getTarget().getId()).isEqualTo("12");
		assertThat(page.get(0).getTarget()).isNull();
		assertThat(notifications.countUnread(ME, since)).isEqualTo(1);
	}

	@Test
	@DisplayName("종류 필터와 본인 행만: 다른 사용자 알림은 목록·수·위치·읽음 어디에도 없다")
	void ownRowsAndCategory() {
		long payment = insert(jdbc, ME, "payment", now.minusMinutes(2), null, null, null);
		insert(jdbc, ME, "settlement", now.minusMinutes(1), null, null, null);
		long others = insert(jdbc, OTHER, "payment", now.minusMinutes(1), null, null, null);

		assertThat(notifications.findPage(ME, NotificationCategory.PAYMENT, null, since, 10))
				.extracting(Notification::getId).containsExactly(payment);
		assertThat(notifications.countUnread(ME, since)).isEqualTo(2);
		assertThat(notifications.findPosition(ME, others, since)).isEmpty();
		assertThat(notifications.markRead(ME, others, since, now)).isFalse();
		assertThat(readAt(jdbc, others)).isNull();
	}

	@Test
	@DisplayName("보관 기간 경계: since 와 같은 시각은 남고 1초 전은 없는 알림")
	void retentionBoundary() {
		long kept = insert(jdbc, ME, "payment", since, null, null, null);
		long expired = insert(jdbc, ME, "payment", since.minusSeconds(1), null, null, null);

		assertThat(notifications.findPage(ME, null, null, since, 10)).extracting(Notification::getId).containsExactly(kept);
		assertThat(notifications.countUnread(ME, since)).isEqualTo(1);
		assertThat(notifications.findPosition(ME, expired, since)).isEmpty();
		assertThat(notifications.markRead(ME, expired, since, now)).isFalse();
	}

	@Test
	@DisplayName("한 건 읽음은 멱등: 두 번째도 true 이고 처음 읽은 시각을 바꾸지 않는다")
	void markReadIdempotent() {
		long id = insert(jdbc, ME, "payment", now.minusMinutes(1), null, null, null);

		assertThat(notifications.markRead(ME, id, since, now.minusSeconds(30))).isTrue();
		assertThat(notifications.markRead(ME, id, since, now)).isTrue();
		assertThat(readAt(jdbc, id)).isEqualTo(now.minusSeconds(30));
		assertThat(notifications.markRead(ME, Long.MAX_VALUE, since, now)).isFalse();
	}

	@Test
	@DisplayName("모두 읽음은 upTo 위치까지만: 그 뒤 도착한 알림(같은 시각의 더 큰 id 포함)·다른 종류·다른 사용자는 그대로")
	void markReadUpTo() {
		LocalDateTime t = now.minusMinutes(10);
		long older = insert(jdbc, ME, "payment", t.minusMinutes(1), null, null, null);
		long alreadyRead = insert(jdbc, ME, "payment", t.minusMinutes(1), null, null, now.minusMinutes(5));
		long settlement = insert(jdbc, ME, "settlement", t.minusMinutes(1), null, null, null);
		long upTo = insert(jdbc, ME, "payment", t, null, null, null);
		long sameTimeNewer = insert(jdbc, ME, "payment", t, null, null, null);
		long arrivedLater = insert(jdbc, ME, "payment", now, null, null, null);
		long others = insert(jdbc, OTHER, "payment", t.minusMinutes(1), null, null, null);

		NotificationCursor position = notifications.findPosition(ME, upTo, since).orElseThrow();
		int updated = notifications.markReadUpTo(ME, NotificationCategory.PAYMENT, position, since, now);

		assertThat(updated).isEqualTo(2);
		assertThat(readAt(jdbc, older)).isEqualTo(now);
		assertThat(readAt(jdbc, upTo)).isEqualTo(now);
		assertThat(readAt(jdbc, alreadyRead)).isEqualTo(now.minusMinutes(5));
		assertThat(readAt(jdbc, settlement)).isNull();
		assertThat(readAt(jdbc, sameTimeNewer)).isNull();
		assertThat(readAt(jdbc, arrivedLater)).isNull();
		assertThat(readAt(jdbc, others)).isNull();

		assertThat(notifications.markReadUpTo(ME, null, position, since, now)).isEqualTo(1); // 종류 없이: settlement 만 남아 있었다
	}

	@Test
	@DisplayName("보관 기간 정리: 기준 시각보다 오래된 행만 limit 건씩 지운다")
	void deleteOlderThan() {
		insert(jdbc, ME, "payment", since.minusDays(1), null, null, null);
		insert(jdbc, ME, "payment", since.minusDays(2), null, null, null);
		insert(jdbc, OTHER, "payment", since.minusDays(3), null, null, null);
		long kept = insert(jdbc, ME, "payment", since, null, null, null);

		assertThat(notifications.deleteOlderThan(since, 2)).isEqualTo(2);
		assertThat(notifications.deleteOlderThan(since, 2)).isEqualTo(1);
		assertThat(notifications.deleteOlderThan(since, 2)).isZero();
		Long remaining = jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id LIKE 'zz\\_notif\\_%'", Long.class);
		assertThat(remaining).isEqualTo(1);
		assertThat(notifications.findPosition(ME, kept, since)).isPresent();
	}
}
