package com.korpay.merchant.notice.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** notice 테이블 매핑 (MyBatis/Lombok 엔티티라 NullAway 검사에서 제외된 패키지) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("notice")
public class NoticeEntity {

	@TableId(value = "id", type = IdType.AUTO)
	private Long id;
	private String category;
	private String title;
	private String body;
	private String imageUrl;
	private Integer imageWidth;
	private Integer imageHeight;
	private String imageAlt;
	private Integer priority;
	private Boolean popup;
	private Boolean active;
	private LocalDateTime startAt;
	private LocalDateTime endAt;
	private LocalDateTime createdAt;
}
