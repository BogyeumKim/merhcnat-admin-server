package com.korpay.merchant.merchant.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** merchant 테이블 매핑(엔티티 패키지는 NullAway 검사 제외) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("merchant")
public class MerchantEntity {

	@TableId(value = "merchant_id", type = IdType.INPUT)
	private String merchantId;
	private String merchantName;
	private String gid;
	/** l1_vid 와 같은 값(레거시 호환 컬럼). 범위 조건에는 l1_vid 를 쓴다 */
	private String vid;
	private String l1Vid;
	private String l2Vid;
	private String l3Vid;
	/** 사업자번호. 범위 조건(CO_NO)에만 쓰고 응답에는 내보내지 않는다 */
	private String companyNumber;
	private Integer smsFlg;
	private Integer keyinFlg;
	private Integer useFlg;
	private Integer paymentType;
}
