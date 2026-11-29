package com.app.demo.merchant.api.dto;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 가맹점 정산 정보(예정 형태). 출처(정산 테이블·외부 시스템)가 정해지면 채운다. 지금은 만들지 않고 상세 응답에서 null 이다.
 * 계좌번호는 전체를 내려주지 않고 끝 4자리만 준다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class SettlementResponse {

	/** 정산 주기(일) */
	private final int cycleDays;

	private final Account account;

	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Account {

		private final String bankName;

		/** 계좌번호 끝 4자리 */
		private final String last4;
	}
}
