package com.korpay.merchant.payment.api.dto;

import com.korpay.merchant.payment.application.PaymentRequestCommand;
import com.korpay.merchant.payment.domain.model.PaymentChannel;
import com.korpay.merchant.support.validation.TextPatterns;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/**
 * 결제 요청 발송(SMS·카카오톡). 상품명·고객 이름은 받은 값으로 길이를 검사하고(웹은 앞뒤 공백을 지워 보낸다), 발송에는 앞뒤 공백을 지운 값을 쓴다.
 * 자유 문구에 링크(URL)·제어문자가 있으면 400(지우지 않고 거절). 발송 횟수 제한·멱등 키는 없다(사용자 결정 2026-12-13).
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class PaymentRequestSendRequest {

	@NotNull(message = "발송 방법을 선택해 주세요")
	private final PaymentChannel channel;

	@NotBlank(message = "가맹점을 선택해 주세요")
	@Size(max = 50, message = "가맹점 번호가 올바르지 않습니다")
	private final String merchantId;

	@NotBlank(message = "상품명을 입력해 주세요")
	@Size(max = 40, message = "상품명은 40자 이하로 입력해 주세요")
	@Pattern(regexp = TextPatterns.PLAIN_TEXT, message = "상품명에 링크(URL)나 특수 제어 문자를 넣을 수 없습니다")
	private final String productName;

	/** 원 단위 정수(소수는 JSON 단계에서 400) */
	@NotNull(message = "결제 금액을 입력해 주세요")
	@Min(value = 1, message = "결제 금액은 1원 이상이어야 합니다")
	@Max(value = 9_999_999_999L, message = "결제 금액은 9,999,999,999원 이하여야 합니다")
	private final Long amount;

	@NotBlank(message = "고객 이름을 입력해 주세요")
	@Size(max = 20, message = "고객 이름은 20자 이하로 입력해 주세요")
	@Pattern(regexp = TextPatterns.PLAIN_TEXT, message = "고객 이름에 링크(URL)나 특수 제어 문자를 넣을 수 없습니다")
	private final String customerName;

	@NotBlank(message = "고객 휴대전화 번호를 입력해 주세요")
	@Pattern(regexp = TextPatterns.MOBILE_PHONE, message = "휴대전화 번호 형식이 올바르지 않습니다")
	private final String customerPhone;

	public PaymentRequestCommand toCommand() {
		return PaymentRequestCommand.with()
				.channel(channel)
				.merchantId(merchantId)
				.productName(productName.strip())
				.amount(amount)
				.customerName(customerName.strip())
				.customerPhone(customerPhone)
				.create();
	}
}
