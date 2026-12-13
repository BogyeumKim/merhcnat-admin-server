package com.korpay.merchant.auth.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.korpay.merchant.auth.infrastructure.persistence.entity.DeviceAttestKeyEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/** device_attest_key 테이블 CRUD (MyBatis-Plus BaseMapper) */
@Mapper
public interface DeviceAttestKeyMapper extends BaseMapper<DeviceAttestKeyEntity> {

	/** 같은 키 ID 를 다시 등록하면(새 nonce 로 검증된 attestation) 기기·공개키·카운터를 새 값으로 바꾼다 */
	@Insert("""
			INSERT INTO device_attest_key (key_id, device_id_hash, credential_data, sign_count, environment, created_at, last_used_at)
			VALUES (#{keyId}, #{deviceIdHash}, #{credentialData}, #{signCount}, #{environment}, #{createdAt}, NULL)
			ON DUPLICATE KEY UPDATE device_id_hash = VALUES(device_id_hash), credential_data = VALUES(credential_data),
			  sign_count = VALUES(sign_count), environment = VALUES(environment), created_at = VALUES(created_at), last_used_at = NULL""")
	int upsert(DeviceAttestKeyEntity entity);
}
