package com.korpay.merchant.notification.domain.repository;

import com.korpay.merchant.notification.domain.model.Notification;
import com.korpay.merchant.notification.domain.model.NotificationCategory;
import com.korpay.merchant.notification.domain.model.NotificationCursor;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * 알림함 저장소. 모든 조회·변경은 수신 사용자(userId) 본인 행만, 보관 시작 시각(since) 이후 행만 다룬다.
 * since 보다 오래된 행은 없는 알림과 같다.
 */
public interface NotificationRepository {

	/** 최신순(createdAt desc, id desc) 으로 after 다음부터 limit 건. category 가 null 이면 전체 */
	List<Notification> findPage(String userId, @Nullable NotificationCategory category, @Nullable NotificationCursor after,
			LocalDateTime since, int limit);

	long countUnread(String userId, LocalDateTime since);

	/** 이 알림의 커서 위치(본인·보관 기간 안일 때만) */
	Optional<NotificationCursor> findPosition(String userId, long id, LocalDateTime since);

	/** 한 건 읽음 표시(이미 읽었으면 그대로). 본인·보관 기간 안의 알림이 있으면 true */
	boolean markRead(String userId, long id, LocalDateTime since, LocalDateTime now);

	/** upTo 위치까지(포함) 안 읽은 알림을 읽음 표시하고 바뀐 건수를 돌려준다. category 가 null 이면 전체 */
	int markReadUpTo(String userId, @Nullable NotificationCategory category, NotificationCursor upTo, LocalDateTime since,
			LocalDateTime now);

	/** before 보다 오래된 행을 최대 limit 건 지우고 지운 건수를 돌려준다(보관 기간 정리) */
	int deleteOlderThan(LocalDateTime before, int limit);
}
