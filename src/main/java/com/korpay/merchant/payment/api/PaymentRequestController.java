package com.korpay.merchant.payment.api;

import com.korpay.merchant.payment.api.dto.PaymentRequestSendRequest;
import com.korpay.merchant.payment.api.dto.PaymentRequestSentResponse;
import com.korpay.merchant.payment.application.PaymentRequestCommand;
import com.korpay.merchant.payment.application.PaymentRequestSent;
import com.korpay.merchant.payment.application.PaymentRequestService;
import com.korpay.merchant.support.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 결제 요청 API(Bearer, 업무 역할). 가맹점은 로그인 사용자의 범위 안이어야 한다 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class PaymentRequestController {

	private final PaymentRequestService paymentRequestService;

	/** SMS·카카오톡 결제 요청 발송. 200 {@code {id, sentAt}} = 발송됨 */
	@PostMapping(value = "/api/payment-requests", consumes = MediaType.APPLICATION_JSON_VALUE)
	public PaymentRequestSentResponse send(
			@AuthenticationPrincipal AuthUser user,
			@Valid @RequestBody PaymentRequestSendRequest request) {

		log.info("Payment request send received");

		PaymentRequestCommand command = request.toCommand();
		PaymentRequestSent sent = paymentRequestService.send(user.getUserId(), command);

		return PaymentRequestSentResponse.from(sent);
	}
}
