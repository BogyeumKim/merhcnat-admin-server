package com.korpay.merchant.merchant.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 가맹점 이용 상태(merchant.use_flg: 0 사용, 그 밖·NULL 은 정지·삭제). key 는 API 값이다. */
@Getter
@RequiredArgsConstructor
public enum MerchantStatus {
	ACTIVE("active"),
	SUSPENDED("suspended");

	private final String key;

	public static Optional<MerchantStatus> fromKey(String key) {
		return Arrays.stream(values()).filter(status -> status.key.equals(key)).findFirst();
	}
}
