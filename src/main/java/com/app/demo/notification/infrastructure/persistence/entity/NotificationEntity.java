package com.app.demo.notification.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** notification 테이블 매핑 (MyBatis/Lombok 엔티티라 NullAway 검사에서 제외된 패키지) */
@Getter
@Setter
@TableName("notification")
public class NotificationEntity {

	@TableId(value = "id", type = IdType.AUTO)
	private Long id;
	private String userId;
	private String category;
	private String title;
	private String body;
	private String targetType;
	private String targetId;
	private LocalDateTime readAt;
	private LocalDateTime createdAt;
}
