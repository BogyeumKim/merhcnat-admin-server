package com.korpay.merchant.appstatus.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** app_version 테이블 매핑 (필수 버전 출시 1건 = 1행, 이력으로 남기고 지우지 않는다. use_flg = 1 인 행만 적용) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("app_version")
public class AppVersionEntity {

	@TableId(value = "id", type = IdType.AUTO)
	private Long id;
	/** IOS | ANDROID */
	private String platform;
	private String version;
	/** 이 시각부터 필수 버전으로 적용 */
	private LocalDateTime forceDt;
	/** 0: 미사용(기본, 미리 등록만), 1: 사용 */
	private Integer useFlg;
	private String memo;
	private LocalDateTime createdAt;
}
