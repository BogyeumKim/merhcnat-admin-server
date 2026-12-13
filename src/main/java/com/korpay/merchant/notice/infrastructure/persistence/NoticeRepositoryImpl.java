package com.korpay.merchant.notice.infrastructure.persistence;

import com.korpay.merchant.notice.domain.model.Notice;
import com.korpay.merchant.notice.domain.model.NoticeCategory;
import com.korpay.merchant.notice.domain.model.NoticeCursor;
import com.korpay.merchant.notice.domain.model.NoticeImage;
import com.korpay.merchant.notice.domain.repository.NoticeRepository;
import com.korpay.merchant.notice.infrastructure.persistence.entity.NoticeEntity;
import com.korpay.merchant.notice.infrastructure.persistence.mapper.NoticeMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** NoticeRepository 의 MyBatis-Plus 구현. 코드표에 없는 category 행은 어디서도 다루지 않는다 */
@Repository
@RequiredArgsConstructor
class NoticeRepositoryImpl implements NoticeRepository {

	private static final List<String> KNOWN_CATEGORIES = Arrays.stream(NoticeCategory.values()).map(NoticeCategory::getKey).toList();

	private final NoticeMapper mapper;
	private final Clock clock;

	@Override
	public List<Notice> findPopups(LocalDateTime now) {
		return mapper.selectList(visible(now).eq(NoticeEntity::getPopup, true)
						.orderByAsc(NoticeEntity::getPriority).orderByDesc(NoticeEntity::getId)).stream()
				.map(this::toDomain).toList();
	}

	@Override
	public Optional<Notice> findLatest(NoticeCategory category, LocalDateTime now) {
		return mapper.selectList(visible(now).eq(NoticeEntity::getCategory, category.getKey())
						.orderByDesc(NoticeEntity::getCreatedAt).orderByDesc(NoticeEntity::getId)
						.last("LIMIT 1")).stream()
				.findFirst().map(this::toDomain);
	}

	@Override
	public List<Notice> findPage(NoticeCategory category, NoticeCursor after, LocalDateTime now, int limit) {
		LambdaQueryWrapper<NoticeEntity> query = visible(now)
				.eq(category != null, NoticeEntity::getCategory, category == null ? null : category.getKey());
		if (after != null) {
			query.and(w -> w.lt(NoticeEntity::getCreatedAt, after.getCreatedAt())
					.or(same -> same.eq(NoticeEntity::getCreatedAt, after.getCreatedAt()).lt(NoticeEntity::getId, after.getId())));
		}
		query.orderByDesc(NoticeEntity::getCreatedAt).orderByDesc(NoticeEntity::getId)
				.last("LIMIT " + limit);
		return mapper.selectList(query).stream().map(this::toDomain).toList();
	}

	@Override
	public Optional<Notice> findVisible(long id, LocalDateTime now) {
		return Optional.ofNullable(mapper.selectOne(visible(now).eq(NoticeEntity::getId, id))).map(this::toDomain);
	}

	/** 활성 + 노출 기간(시작/종료 null 은 제한 없음) 안 + 코드표에 있는 종류의 공지 조건 */
	private static LambdaQueryWrapper<NoticeEntity> visible(LocalDateTime now) {
		return Wrappers.lambdaQuery(NoticeEntity.class).eq(NoticeEntity::getActive, true)
				.in(NoticeEntity::getCategory, KNOWN_CATEGORIES)
				.and(w -> w.isNull(NoticeEntity::getStartAt).or().le(NoticeEntity::getStartAt, now))
				.and(w -> w.isNull(NoticeEntity::getEndAt).or().ge(NoticeEntity::getEndAt, now));
	}

	private Notice toDomain(NoticeEntity e) {
		NoticeImage image = null;
		if (e.getImageUrl() != null && e.getImageWidth() != null && e.getImageHeight() != null) {
			image = NoticeImage.with()
					.url(e.getImageUrl())
					.width(e.getImageWidth())
					.height(e.getImageHeight())
					.alt(e.getImageAlt())
					.create();
		}
		LocalDateTime createdAt = e.getCreatedAt() == null ? LocalDateTime.now(clock) : e.getCreatedAt();
		NoticeCategory category = NoticeCategory.fromKey(e.getCategory()).orElseThrow(); // visible() 이 코드표 값만 읽는다
		return Notice.with()
				.id(String.valueOf(e.getId()))
				.category(category)
				.title(Objects.requireNonNullElse(e.getTitle(), ""))
				.body(Objects.requireNonNullElse(e.getBody(), ""))
				.image(image)
				.createdAt(createdAt)
				.create();
	}
}
