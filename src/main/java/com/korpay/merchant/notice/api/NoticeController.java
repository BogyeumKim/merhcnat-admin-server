package com.korpay.merchant.notice.api;

import com.korpay.merchant.notice.api.dto.NoticeDetailResponse;
import com.korpay.merchant.notice.api.dto.NoticeListRequest;
import com.korpay.merchant.notice.api.dto.NoticeListResponse;
import com.korpay.merchant.notice.api.dto.NoticePopupResponse;
import com.korpay.merchant.notice.application.NoticeListQuery;
import com.korpay.merchant.notice.application.NoticeService;
import com.korpay.merchant.notice.domain.model.Notice;
import com.korpay.merchant.notice.domain.model.NoticePage;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 공지 API (Bearer + 업무 역할). 노출 중(활성 + 노출 기간)인 공지만 내보낸다 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class NoticeController {

	private final NoticeService noticeService;

	/** 로그인 후 팝업으로 띄울 공지 목록 (우선순위 순) */
	@GetMapping("/api/notices/popup")
	public NoticePopupResponse popup() {
		log.info("Notice popup received");

		List<Notice> notices = noticeService.popups();

		return NoticePopupResponse.from(notices);
	}

	/** 공지 목록(최신순, 커서 페이지, 종류 필터) */
	@GetMapping("/api/notices")
	public NoticeListResponse list(@Valid @ModelAttribute NoticeListRequest request) {
		log.info("Notice list received");

		NoticeListQuery query = request.toCommand();
		NoticePage page = noticeService.list(query);

		return NoticeListResponse.from(page);
	}

	/** 공지 상세 */
	@GetMapping("/api/notices/{id}")
	public NoticeDetailResponse detail(@PathVariable("id") long id) {
		log.info("Notice detail received");

		Notice notice = noticeService.detail(id);

		return NoticeDetailResponse.from(notice);
	}
}
