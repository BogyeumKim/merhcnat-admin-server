package com.korpay.merchant.payment.application;

import com.korpay.merchant.payment.domain.model.PaymentChannel;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 결제 요청 발송 입력(검증을 마친 값) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PaymentRequestCommand {

	private final PaymentChannel channel;

	private final String merchantId;

	private final String productName;

	private final long amount;

	private final String customerName;

	private final String customerPhone;
}
