package com.korpay.merchant.notification.application;

import com.korpay.merchant.notification.domain.exception.NotificationErrorCode;
import com.korpay.merchant.notification.domain.model.Notification;
import com.korpay.merchant.notification.domain.model.NotificationCursor;
import com.korpay.merchant.notification.domain.model.NotificationPage;
import com.korpay.merchant.notification.domain.repository.NotificationRepository;
import com.korpay.merchant.support.exception.BusinessException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 알림함 조회·읽음 처리. 로그인 사용자 본인의 알림만, 보관 기간(notification.retention-days) 안의 알림만 다룬다.
 * 알림 생성(결제·정산·보안 이벤트)과 푸시 발송은 이 서비스 범위가 아니다.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

	private final NotificationRepository notifications;
	private final NotificationProperties properties;
	private final Clock clock;

	/** 최신순 한 페이지. 한 건 더 읽어 다음 페이지가 있는지 판단한다 */
	public NotificationPage list(String userId, NotificationListQuery query) {
		List<Notification> rows = notifications.findPage(userId, query.getCategory(), query.getCursor(), retentionStart(),
				query.getSize() + 1);
		boolean hasNext = rows.size() > query.getSize();
		List<Notification> items = hasNext ? rows.subList(0, query.getSize()) : rows;
		NotificationCursor nextCursor = hasNext ? items.getLast().cursor() : null;
		return NotificationPage.of(items, hasNext, nextCursor);
	}

	public long unreadCount(String userId) {
		return notifications.countUnread(userId, retentionStart());
	}

	/** 한 건 읽음(이미 읽었어도 성공). 없거나 다른 사용자·보관 기간이 지난 알림이면 400 NOTIFICATION_NOT_FOUND */
	public void markRead(String userId, long notificationId) {
		boolean found = notifications.markRead(userId, notificationId, retentionStart(), LocalDateTime.now(clock));
		if (!found) {
			throw new BusinessException(NotificationErrorCode.NOTIFICATION_NOT_FOUND);
		}
	}

	/**
	 * 모두 읽음. 앱이 마지막으로 받은 알림(upToId)까지만 읽음 표시해서, 누르는 사이 도착한 새 알림은 안 읽음으로 남긴다.
	 * upToId 가 본인 알림이 아니면 400 NOTIFICATION_NOT_FOUND. 바뀐 건수를 돌려준다.
	 */
	public int markAllRead(String userId, ReadAllCommand command) {
		LocalDateTime since = retentionStart();
		NotificationCursor upTo = notifications.findPosition(userId, command.getUpToId(), since)
				.orElseThrow(() -> new BusinessException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
		return notifications.markReadUpTo(userId, command.getCategory(), upTo, since, LocalDateTime.now(clock));
	}

	/** 이 시각 이전 알림은 보관 기간이 지나 없는 알림으로 본다 */
	private LocalDateTime retentionStart() {
		return LocalDateTime.now(clock).minusDays(properties.getRetentionDays());
	}
}
