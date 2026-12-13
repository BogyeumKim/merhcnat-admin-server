package com.korpay.merchant.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회사 운영 user 테이블 매핑(컬럼 추가 불가, last_change_pw 는 있다고 가정). user 는 MySQL 예약어라 백틱. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("`user`")
public class UserEntity {

	@TableId(value = "user_id", type = IdType.INPUT)
	private String userId;
	/** 비밀번호 해시({@link com.korpay.merchant.user.domain.model.PasswordHash}). 평문은 저장하지 않는다 */
	private String password;
	private Integer loginType;
	private Integer userType;
	private Integer passwordFailCount;
	/** KMS 암호문. {@link com.korpay.merchant.support.crypto.KmsCipher} 로 복호화한다 */
	private String phoneNumberEnc;
	/** KMS 암호문. {@link com.korpay.merchant.support.crypto.KmsCipher} 로 복호화한다 */
	private String emailEnc;
	private String totpSecret;
	private LocalDateTime lastChangePw;
	private String oldPassword1;
	private String oldPassword2;
	private String oldPassword3;
	private Integer useType;
	private Integer tmpPassword;
	/** 범위 ID: 가맹점(MID) 계정의 merchant_id */
	private String mid;
	/** 범위 ID: 그룹(GID) 계정의 gid */
	private String gid;
	/** 범위 ID: 대리점 계정의 vid(L3·L2·L1 은 사용자 종류에 따라 l3/l2/l1_vid, VGRP 는 group_vid.group_id) */
	private String vid;
	/** 범위 ID: 사업자(CO_NO) 계정의 사업자번호 */
	private String cono;
}
