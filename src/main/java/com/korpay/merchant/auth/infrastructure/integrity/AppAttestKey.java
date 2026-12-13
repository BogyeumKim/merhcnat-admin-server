package com.korpay.merchant.auth.infrastructure.integrity;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 등록된 App Attest 키: 기기 ID 해시, attested credential data(공개키 포함), 마지막 서명 카운터 */
@Getter
@AllArgsConstructor(staticName = "of")
public class AppAttestKey {

	private final String deviceIdHash;

	private final byte[] credentialData;

	private final long signCount;
}
