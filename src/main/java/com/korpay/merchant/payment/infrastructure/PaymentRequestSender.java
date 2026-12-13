package com.korpay.merchant.payment.infrastructure;

import com.korpay.merchant.payment.application.PaymentRequestCommand;

/** 결제 요청 문자·카카오톡 발송. 지금은 더미 구현뿐이고, 실제 발송 구현으로 교체 예정 */
public interface PaymentRequestSender {

	void send(String requestId, PaymentRequestCommand command);
}
