package com.korpay.merchant.payment.application;

import com.korpay.merchant.merchant.application.MerchantService;
import com.korpay.merchant.merchant.domain.model.MerchantFeature;
import com.korpay.merchant.payment.domain.model.PaymentChannel;
import com.korpay.merchant.payment.infrastructure.PaymentRequestSender;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 결제 요청 발송: 범위·기능 상태를 다시 확인한 뒤 발송한다 */
@Service
@RequiredArgsConstructor
public class PaymentRequestService {

	private final MerchantService merchantService;
	private final PaymentRequestSender sender;
	private final Clock clock;

	/** 범위 밖·없는 가맹점 400 MERCHANT_NOT_FOUND, 그 경로의 기능이 available 이 아니면 400 MERCHANT_FEATURE_UNAVAILABLE */
	public PaymentRequestSent send(String userId, PaymentRequestCommand command) {
		merchantService.requireFeatureAvailable(userId, command.getMerchantId(), featureOf(command.getChannel()));

		String requestId = UUID.randomUUID().toString();
		sender.send(requestId, command);

		return PaymentRequestSent.of(requestId, OffsetDateTime.now(clock).withNano(0));
	}

	private static MerchantFeature featureOf(PaymentChannel channel) {
		return switch (channel) {
			case SMS -> MerchantFeature.SMS_REQUEST;
			case KAKAO -> MerchantFeature.KAKAO_REQUEST;
		};
	}
}
