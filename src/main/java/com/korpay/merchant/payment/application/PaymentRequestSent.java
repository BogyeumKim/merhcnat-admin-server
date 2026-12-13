package com.korpay.merchant.payment.application;

import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 발송 결과: 요청 ID 와 발송 시각 */
@Getter
@AllArgsConstructor(staticName = "of")
public class PaymentRequestSent {

	private final String id;

	private final OffsetDateTime sentAt;
}
