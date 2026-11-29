package com.app.demo.merchant.infrastructure.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** merchant 테이블 매핑 (MyBatis/Lombok 엔티티라 NullAway 검사에서 제외된 패키지) */
@Getter
@Setter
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
