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

/** app_maintenance 테이블 매핑 (점검 기간 1건 = 1행, 여러 건 예약 가능, use_flg = 1 인 행만 점검으로 친다) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("app_maintenance")
public class AppMaintenanceEntity {

	@TableId(value = "id", type = IdType.AUTO)
	private Long id;
	private LocalDateTime frDt;
	private LocalDateTime toDt;
	/** 0: 미사용(기본, 미리 등록만), 1: 사용 */
	private Integer useFlg;
	private LocalDateTime createdAt;
}
