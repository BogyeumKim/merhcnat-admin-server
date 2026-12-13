package com.korpay.merchant.payment.infrastructure;

import com.korpay.merchant.payment.application.PaymentRequestCommand;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 샘플 발송기: 실제로 보내지 않고 로그만 남긴다(사용자 결정 2026-12-13 — 200 이면 발송된 것으로 본다).
 * 고객 이름·전화번호·상품명은 로그에 남기지 않는다. 운영 전 실제 발송 구현으로 교체한다.
 */
@Slf4j
@Component
public class DummyPaymentRequestSender implements PaymentRequestSender {

	@Override
	public void send(String requestId, PaymentRequestCommand command) {
		log.info("[DUMMY] payment request sent id={} channel={} merchantId={} amount={}",
				requestId, command.getChannel(), command.getMerchantId(), command.getAmount());
	}
}
