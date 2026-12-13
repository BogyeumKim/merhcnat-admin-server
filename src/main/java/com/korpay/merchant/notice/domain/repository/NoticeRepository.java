package com.korpay.merchant.notice.domain.repository;

import com.korpay.merchant.notice.domain.model.Notice;
import com.korpay.merchant.notice.domain.model.NoticeCategory;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** 공지 저장소. 모든 조회는 노출 중(활성 + 노출 기간)이고 종류가 코드표에 있는 공지만 다룬다 */
public interface NoticeRepository {

	/** 노출 기간 안에 있는 팝업 공지를 우선순위(작은 값이 먼저) → 최신순으로 돌려준다. */
	List<Notice> findPopups(LocalDateTime now);

	/** 노출 중인 이 종류의 가장 최근 공지 1건 (홈 요약용) */
	Optional<Notice> findLatest(NoticeCategory category, LocalDateTime now);

	/** 최신순(createdAt desc, id desc) 한 페이지. category 가 null 이면 전체, after 가 null 이면 첫 페이지 */
	List<Notice> findPage(@Nullable NoticeCategory category, @Nullable NoticeCursor after, LocalDateTime now, int limit);

	/** 노출 중인 공지 1건(상세) */
	Optional<Notice> findVisible(long id, LocalDateTime now);
}
