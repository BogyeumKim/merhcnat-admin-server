package com.korpay.merchant.auth.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** device_attest_key 테이블 매핑(iOS App Attest 키). MyBatis/Lombok 엔티티라 NullAway 검사에서 제외된 패키지 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("device_attest_key")
public class DeviceAttestKeyEntity {

	@TableId(value = "key_id", type = IdType.INPUT)
	private String keyId;
	private String deviceIdHash;
	private String credentialData;
	private Long signCount;
	private String environment;
	private LocalDateTime createdAt;
	private LocalDateTime lastUsedAt;
}
