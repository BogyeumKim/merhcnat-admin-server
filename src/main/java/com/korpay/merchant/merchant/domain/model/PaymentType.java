package com.korpay.merchant.merchant.domain.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/** 가맹점 결제 유형(merchant.payment_type). 단말기·키오스크는 결제 요청 기능(SMS·카카오·키인)을 절대 쓸 수 없다. */
@Getter
@RequiredArgsConstructor
public enum PaymentType {
	TERMINAL(1),
	KIOSK(2),
	KEYIN(3),
	ONLINE_AUTH(4),
	EASY_PAY(6);

	private final int code;

	/** 코드표에 없는 값·null 은 empty */
	public static Optional<PaymentType> fromCode(@Nullable Integer code) {
		if (code == null) {
			return Optional.empty();
		}
		return Arrays.stream(values()).filter(type -> type.code == code).findFirst();
	}

	/** 결제 요청 기능(SMS·카카오·키인)을 쓸 수 있는 유형인가. 단말기·키오스크는 설정과 무관하게 항상 false */
	public boolean supportsPaymentRequest() {
		return this != TERMINAL && this != KIOSK;
	}
}
