package com.korpay.merchant.notice.application;

import com.korpay.merchant.notice.domain.exception.NoticeErrorCode;
import com.korpay.merchant.notice.domain.model.Notice;
import com.korpay.merchant.notice.domain.model.NoticeCategory;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import com.korpay.merchant.notice.domain.model.NoticePage;
import com.korpay.merchant.notice.domain.repository.NoticeRepository;
import com.korpay.merchant.support.exception.BusinessException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 공지 조회 유스케이스. 노출 대상/기간/우선순위 선별은 서버가 하고 앱은 거르지 않는다. */
@Service
@RequiredArgsConstructor
public class NoticeService {

	private final NoticeRepository notices;
	private final Clock clock;

	/** 로그인 후 보여줄 팝업 공지 (없으면 빈 목록) */
	public List<Notice> popups() {
		return notices.findPopups(LocalDateTime.now(clock));
	}

	/** 노출 중인 이 종류의 가장 최근 공지 1건 (홈 요약용) */
	public Optional<Notice> latestNotice(NoticeCategory category) {
		return notices.findLatest(category, LocalDateTime.now(clock));
	}

	/** 최신순 한 페이지. 한 건 더 읽어 다음 페이지가 있는지 판단한다 */
	public NoticePage list(NoticeListQuery query) {
		List<Notice> rows = notices.findPage(query.getCategory(), query.getCursor(), LocalDateTime.now(clock), query.getSize() + 1);
		boolean hasNext = rows.size() > query.getSize();
		List<Notice> items = hasNext ? rows.subList(0, query.getSize()) : rows;
		NoticeCursor nextCursor = hasNext ? items.getLast().cursor() : null;
		return NoticePage.of(items, hasNext, nextCursor);
	}

	/** 공지 상세. 없거나 비활성·노출 기간 밖·모르는 종류면 400 NOTICE_NOT_FOUND */
	public Notice detail(long id) {
		return notices.findVisible(id, LocalDateTime.now(clock))
				.orElseThrow(() -> new BusinessException(NoticeErrorCode.NOTICE_NOT_FOUND));
	}
}
