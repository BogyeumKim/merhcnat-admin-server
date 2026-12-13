package com.korpay.merchant.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.korpay.merchant.notification.domain.exception.NotificationErrorCode;
import com.korpay.merchant.notification.domain.model.Notification;
import com.korpay.merchant.notification.domain.model.NotificationCategory;
import com.korpay.merchant.notification.domain.model.NotificationCursor;
import com.korpay.merchant.notification.domain.model.NotificationPage;
import com.korpay.merchant.notification.domain.repository.NotificationRepository;
import com.korpay.merchant.support.exception.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 알림함 서비스: 다음 페이지 판단·커서, 보관 시작 시각, 없는 알림 오류, 정리 작업 묶음 반복 */
class NotificationServiceTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZONE);
	private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
	private static final LocalDateTime SINCE = NOW.minusDays(90);
	private static final NotificationProperties PROPERTIES = new NotificationProperties(90, "0 30 4 * * *", 2);

	private final NotificationRepository repository = mock(NotificationRepository.class);
	private final NotificationService service = new NotificationService(repository, PROPERTIES, CLOCK);

	@Test
	@DisplayName("size+1 건을 읽어 다음 페이지가 있으면 size 건만 주고 마지막 항목 위치를 커서로 준다")
	void listHasNext() {
		when(repository.findPage("u", null, null, SINCE, 3)).thenReturn(rows(3));

		NotificationPage page = service.list("u", NotificationListQuery.with().size(2).create());

		assertThat(page.getItems()).hasSize(2);
		assertThat(page.hasNext()).isTrue();
		assertThat(page.getNextCursor()).isEqualTo(NotificationCursor.of(NOW.minusMinutes(2), 2));
	}

	@Test
	@DisplayName("마지막 페이지는 hasNext=false, 커서 없음")
	void listLastPage() {
		when(repository.findPage("u", NotificationCategory.PAYMENT, null, SINCE, 3)).thenReturn(rows(2));

		NotificationPage page = service.list("u", NotificationListQuery.with().category(NotificationCategory.PAYMENT).size(2).create());

		assertThat(page.getItems()).hasSize(2);
		assertThat(page.hasNext()).isFalse();
		assertThat(page.getNextCursor()).isNull();
	}

	@Test
	@DisplayName("읽음 대상이 없으면 400 NOTIFICATION_NOT_FOUND, 모두 읽음의 upToId 가 없어도 같다")
	void notFound() {
		when(repository.markRead("u", 9, SINCE, NOW)).thenReturn(false);
		when(repository.findPosition("u", 9, SINCE)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.markRead("u", 9))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
		assertThatThrownBy(() -> service.markAllRead("u", ReadAllCommand.with().upToId(9).create()))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
	}

	@Test
	@DisplayName("정리 작업: 한 묶음이 가득 차면 다시 지우고, 덜 차면 멈춘다")
	void retentionJobLoops() {
		when(repository.deleteOlderThan(eq(SINCE), anyInt())).thenReturn(2, 2, 1);

		new NotificationRetentionJob(repository, PROPERTIES, CLOCK).purgeExpired();

		verify(repository, times(3)).deleteOlderThan(SINCE, 2);
		verify(repository, times(0)).markRead(any(), anyLong(), any(), any());
	}

	/** id 1..n, 1분씩 오래된 알림 */
	private static List<Notification> rows(int n) {
		return LongStream.rangeClosed(1, n).mapToObj(id -> Notification.with()
				.id(id)
				.category(NotificationCategory.PAYMENT)
				.title("t")
				.body("b")
				.read(false)
				.createdAt(NOW.minusMinutes(id))
				.create()).toList();
	}
}
