package com.korpay.merchant.notice.infrastructure.persistence;

import static com.korpay.merchant.notice.NoticeTestTable.insert;
import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.notice.NoticeTestTable;
import com.korpay.merchant.notice.domain.model.Notice;
import com.korpay.merchant.notice.domain.model.NoticeCategory;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import com.korpay.merchant.notice.domain.repository.NoticeRepository;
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

/**
 * 공지 SQL: 종류별 최신, 노출 조건(비활성·기간 밖·모르는 종류 제외), keyset 커서 경계(같은 시각), 상세. 로컬 DB 실제 실행.
 * 테스트 행은 미래 시각(now + 10일 이후)으로 넣어 기존 공지보다 항상 최신이 되게 한다.
 */
@ActiveProfiles("local")
@SpringBootTest
class NoticeRepositoryImplTest {

	@Autowired
	NoticeRepository notices;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	Clock clock;

	private LocalDateTime now;
	private LocalDateTime base;

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		base = now.plusDays(10);
		NoticeTestTable.ensure(jdbc);
		NoticeTestTable.cleanUp(jdbc);
	}

	@AfterEach
	void tearDown() {
		NoticeTestTable.cleanUp(jdbc);
	}

	@Test
	@DisplayName("종류별 최신 1건: 비활성·기간 밖·모르는 종류는 건너뛴다")
	void latestByCategory() {
		long general = insert(jdbc, "general", "general", base);
		long installment = insert(jdbc, "installment", "installment", base.minusMinutes(5));
		insert(jdbc, "inactive", "installment", base.plusMinutes(1), false, null, null, false, 0);
		insert(jdbc, "not_started", "installment", base.plusMinutes(2), true, now.plusDays(1), null, false, 0);
		insert(jdbc, "ended", "general", base.plusMinutes(3), true, null, now.minusMinutes(1), false, 0);
		insert(jdbc, "unknown", "marketing", base.plusMinutes(4));

		assertThat(notices.findLatest(NoticeCategory.GENERAL, now)).map(Notice::getId).contains(String.valueOf(general));
		assertThat(notices.findLatest(NoticeCategory.INSTALLMENT, now)).map(Notice::getId).contains(String.valueOf(installment));
		assertThat(notices.findLatest(NoticeCategory.INSTALLMENT, now)).map(Notice::getCategory).contains(NoticeCategory.INSTALLMENT);
	}

	@Test
	@DisplayName("커서로 넘기면 같은 시각 공지도 빠짐·중복 없이 최신순(createdAt desc, id desc), category 필터")
	void keysetPaging() {
		List<Long> tied = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			tied.add(insert(jdbc, "tie" + i, "general", base));
		}
		long newest = insert(jdbc, "newest", "installment", base.plusMinutes(1));
		insert(jdbc, "unknown", "marketing", base.plusMinutes(2));
		List<Long> expected = new ArrayList<>();
		expected.add(newest);
		expected.addAll(tied.reversed());

		List<Long> seen = new ArrayList<>();
		NoticeCursor cursor = null;
		for (int page = 0; page < 3; page++) {
			List<Notice> rows = notices.findPage(null, cursor, now, 2);
			rows.forEach(n -> seen.add(Long.parseLong(n.getId())));
			cursor = rows.getLast().cursor();
		}
		assertThat(seen).startsWith(expected.toArray(Long[]::new));

		List<Notice> installments = notices.findPage(NoticeCategory.INSTALLMENT, null, now, 50);
		assertThat(installments).allMatch(n -> n.getCategory() == NoticeCategory.INSTALLMENT);
		assertThat(installments.getFirst().getId()).isEqualTo(String.valueOf(newest));
	}

	@Test
	@DisplayName("상세: 노출 중이면 조회, 비활성·기간 밖·모르는 종류·없는 id 는 빈 값")
	void findVisible() {
		long visible = insert(jdbc, "visible", "general", base);
		long inactive = insert(jdbc, "inactive", "general", base, false, null, null, false, 0);
		long ended = insert(jdbc, "ended", "general", base, true, null, now.minusMinutes(1), false, 0);
		long unknown = insert(jdbc, "unknown", "marketing", base);

		assertThat(notices.findVisible(visible, now)).map(Notice::getTitle).contains(NoticeTestTable.TITLE_PREFIX + "visible");
		assertThat(notices.findVisible(inactive, now)).isEmpty();
		assertThat(notices.findVisible(ended, now)).isEmpty();
		assertThat(notices.findVisible(unknown, now)).isEmpty();
		assertThat(notices.findVisible(999_999_999_999L, now)).isEmpty();
	}
}
