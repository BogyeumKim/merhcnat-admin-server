package com.korpay.merchant.payment.api.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.korpay.merchant.payment.application.PaymentRequestSent;
import java.time.format.DateTimeFormatter;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 200 = 발송됨. {@code {id, sentAt}} (sentAt 은 ISO-8601 + 오프셋) */
@JsonPropertyOrder({"id", "sentAt"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PaymentRequestSentResponse {

	private final String id;

	private final String sentAt;

	public static PaymentRequestSentResponse from(PaymentRequestSent sent) {
		return PaymentRequestSentResponse.with()
				.id(sent.getId())
				.sentAt(sent.getSentAt().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
				.create();
	}
}
