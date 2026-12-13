package com.korpay.merchant.notification.infrastructure.persistence;

import com.korpay.merchant.notification.domain.model.Notification;
import com.korpay.merchant.notification.domain.model.NotificationCategory;
import com.korpay.merchant.notification.domain.model.NotificationCursor;
import com.korpay.merchant.notification.domain.model.NotificationTarget;
import com.korpay.merchant.notification.domain.model.NotificationTargetType;
import com.korpay.merchant.notification.domain.repository.NotificationRepository;
import com.korpay.merchant.notification.infrastructure.persistence.entity.NotificationEntity;
import com.korpay.merchant.notification.infrastructure.persistence.mapper.NotificationMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * NotificationRepository 의 MyBatis-Plus 구현.
 * 정렬·커서는 (created_at desc, id desc) keyset 이고, 코드표에 없는 category 행은 어디서도 다루지 않는다.
 */
@Repository
@RequiredArgsConstructor
class NotificationRepositoryImpl implements NotificationRepository {

	private static final List<String> KNOWN_CATEGORIES = Arrays.stream(NotificationCategory.values())
			.map(NotificationCategory::getKey).toList();

	private final NotificationMapper mapper;

	@Override
	public List<Notification> findPage(String userId, NotificationCategory category, NotificationCursor after,
			LocalDateTime since, int limit) {
		LambdaQueryWrapper<NotificationEntity> query = mine(userId, since)
				.eq(category != null, NotificationEntity::getCategory, category == null ? null : category.getKey());
		if (after != null) {
			query.and(w -> w.lt(NotificationEntity::getCreatedAt, after.getCreatedAt())
					.or(same -> same.eq(NotificationEntity::getCreatedAt, after.getCreatedAt()).lt(NotificationEntity::getId, after.getId())));
		}
		query.orderByDesc(NotificationEntity::getCreatedAt).orderByDesc(NotificationEntity::getId)
				.last("LIMIT " + limit);
		return mapper.selectList(query).stream().map(NotificationRepositoryImpl::toDomain).toList();
	}

	@Override
	public long countUnread(String userId, LocalDateTime since) {
		return mapper.selectCount(mine(userId, since).isNull(NotificationEntity::getReadAt));
	}

	@Override
	public Optional<NotificationCursor> findPosition(String userId, long id, LocalDateTime since) {
		NotificationEntity row = mapper.selectOne(mine(userId, since).eq(NotificationEntity::getId, id));
		return Optional.ofNullable(row).map(r -> NotificationCursor.of(r.getCreatedAt(), r.getId()));
	}

	@Override
	public boolean markRead(String userId, long id, LocalDateTime since, LocalDateTime now) {
		// 이미 읽은 행도 "조건에 맞은 행"으로 세므로(Connector/J 기본) 있으면 1 → 멱등 + 없는 알림 판별을 한 문장으로
		LambdaUpdateWrapper<NotificationEntity> update = mineUpdate(userId, since)
				.eq(NotificationEntity::getId, id)
				.setSql("read_at = COALESCE(read_at, {0})", now);
		return mapper.update(null, update) == 1;
	}

	@Override
	public int markReadUpTo(String userId, NotificationCategory category, NotificationCursor upTo, LocalDateTime since,
			LocalDateTime now) {
		LambdaUpdateWrapper<NotificationEntity> update = mineUpdate(userId, since)
				.eq(category != null, NotificationEntity::getCategory, category == null ? null : category.getKey())
				.isNull(NotificationEntity::getReadAt)
				.and(w -> w.lt(NotificationEntity::getCreatedAt, upTo.getCreatedAt())
						.or(same -> same.eq(NotificationEntity::getCreatedAt, upTo.getCreatedAt()).le(NotificationEntity::getId, upTo.getId())))
				.set(NotificationEntity::getReadAt, now);
		return mapper.update(null, update);
	}

	@Override
	public int deleteOlderThan(LocalDateTime before, int limit) {
		return mapper.delete(Wrappers.lambdaQuery(NotificationEntity.class)
				.lt(NotificationEntity::getCreatedAt, before)
				.last("LIMIT " + limit));
	}

	/** 본인 행 + 보관 기간 안 + 코드표에 있는 종류 */
	private static LambdaQueryWrapper<NotificationEntity> mine(String userId, LocalDateTime since) {
		return Wrappers.lambdaQuery(NotificationEntity.class)
				.eq(NotificationEntity::getUserId, userId)
				.ge(NotificationEntity::getCreatedAt, since)
				.in(NotificationEntity::getCategory, KNOWN_CATEGORIES);
	}

	private static LambdaUpdateWrapper<NotificationEntity> mineUpdate(String userId, LocalDateTime since) {
		return Wrappers.lambdaUpdate(NotificationEntity.class)
				.eq(NotificationEntity::getUserId, userId)
				.ge(NotificationEntity::getCreatedAt, since)
				.in(NotificationEntity::getCategory, KNOWN_CATEGORIES);
	}

	private static Notification toDomain(NotificationEntity e) {
		NotificationCategory category = NotificationCategory.fromKey(e.getCategory()).orElseThrow(); // mine() 이 코드표 값만 읽는다
		return Notification.with()
				.id(e.getId())
				.category(category)
				.title(Objects.requireNonNullElse(e.getTitle(), ""))
				.body(Objects.requireNonNullElse(e.getBody(), ""))
				.target(target(e))
				.read(e.getReadAt() != null)
				.createdAt(e.getCreatedAt())
				.create();
	}

	/** 대상 종류가 코드표에 없거나 ID 가 비면 이동 대상 없음 */
	private static NotificationTarget target(NotificationEntity e) {
		if (e.getTargetType() == null || e.getTargetId() == null || e.getTargetId().isBlank()) {
			return null;
		}
		return NotificationTargetType.fromKey(e.getTargetType())
				.map(type -> NotificationTarget.of(type, e.getTargetId()))
				.orElse(null);
	}
}
