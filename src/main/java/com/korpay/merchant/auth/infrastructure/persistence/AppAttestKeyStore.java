package com.korpay.merchant.auth.infrastructure.persistence;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.korpay.merchant.auth.infrastructure.integrity.AppAttestKey;
import com.korpay.merchant.auth.infrastructure.persistence.entity.DeviceAttestKeyEntity;
import com.korpay.merchant.auth.infrastructure.persistence.mapper.DeviceAttestKeyMapper;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** iOS App Attest 키 저장소(device_attest_key). 키 ID 는 표준 base64 문자열(앱 generateKey 값과 같은 표기) */
@Repository
@RequiredArgsConstructor
public class AppAttestKeyStore {

	private final DeviceAttestKeyMapper mapper;

	/** attestation 이 검증된 키를 저장한다(같은 키 ID 재등록은 새 값으로 바꾼다) */
	public void save(String keyId, String deviceIdHash, byte[] credentialData, String environment, LocalDateTime now) {
		mapper.upsert(DeviceAttestKeyEntity.with()
				.keyId(keyId)
				.deviceIdHash(deviceIdHash)
				.credentialData(Base64.getEncoder().encodeToString(credentialData))
				.signCount(0L)
				.environment(environment)
				.createdAt(now)
				.create());
	}

	public Optional<AppAttestKey> find(String keyId) {
		return Optional.ofNullable(mapper.selectById(keyId))
				.map(entity -> AppAttestKey.of(entity.getDeviceIdHash(), Base64.getDecoder().decode(entity.getCredentialData()),
						entity.getSignCount()));
	}

	/**
	 * 카운터를 올린다. 저장된 값보다 클 때만 바꾸는 조건부 UPDATE 한 문장이라, 같은 assertion 을 동시에 두 번 보내도 한 번만 성공한다.
	 * @return 바뀌었으면 true(재사용·되감긴 카운터면 false)
	 */
	public boolean advanceCounter(String keyId, long signCount, LocalDateTime now) {
		return mapper.update(null, Wrappers.lambdaUpdate(DeviceAttestKeyEntity.class)
				.set(DeviceAttestKeyEntity::getSignCount, signCount)
				.set(DeviceAttestKeyEntity::getLastUsedAt, now)
				.eq(DeviceAttestKeyEntity::getKeyId, keyId)
				.lt(DeviceAttestKeyEntity::getSignCount, signCount)) == 1;
	}
}
