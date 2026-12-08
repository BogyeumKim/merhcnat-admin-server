package com.app.demo.notification.api;

import com.app.demo.notification.api.dto.NotificationListRequest;
import com.app.demo.notification.api.dto.NotificationListResponse;
import com.app.demo.notification.api.dto.ReadAllRequest;
import com.app.demo.notification.api.dto.ReadAllResponse;
import com.app.demo.notification.api.dto.ReadResponse;
import com.app.demo.notification.api.dto.UnreadCountResponse;
import com.app.demo.notification.application.NotificationListQuery;
import com.app.demo.notification.application.NotificationService;
import com.app.demo.notification.application.ReadAllCommand;
import com.app.demo.notification.domain.model.NotificationPage;
import com.app.demo.support.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 알림함 API(Bearer + 업무 역할). 로그인 사용자 본인의 알림만 다룬다 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class NotificationController {

	private final NotificationService notificationService;

	/** 알림 목록(최신순, 커서 페이지, 종류 필터) */
	@GetMapping("/api/notifications")
	public NotificationListResponse list(@AuthenticationPrincipal AuthUser user, @Valid @ModelAttribute NotificationListRequest request) {
		log.info("Notification list received");

		NotificationListQuery query = request.toCommand();
		NotificationPage page = notificationService.list(user.getUserId(), query);

		return NotificationListResponse.from(page);
	}

	/** 안 읽은 알림 수(배지) */
	@GetMapping("/api/notifications/unread-count")
	public UnreadCountResponse unreadCount(@AuthenticationPrincipal AuthUser user) {
		log.info("Notification unread count received");

		long unreadCount = notificationService.unreadCount(user.getUserId());

		return UnreadCountResponse.from(unreadCount);
	}

	/** 한 건 읽음(멱등) */
	@PostMapping("/api/notifications/{id}/read")
	public ReadResponse read(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
		log.info("Notification read received");

		notificationService.markRead(user.getUserId(), id);

		return ReadResponse.done();
	}

	/** 모두 읽음(upToId 까지, 종류 지정 가능) */
	@PostMapping(path = "/api/notifications/read-all", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ReadAllResponse readAll(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ReadAllRequest request) {
		log.info("Notification read all received");

		ReadAllCommand command = request.toCommand();
		int updatedCount = notificationService.markAllRead(user.getUserId(), command);

		return ReadAllResponse.from(updatedCount);
	}
}
