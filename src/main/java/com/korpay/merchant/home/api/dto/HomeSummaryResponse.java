package com.korpay.merchant.home.api.dto;

import com.korpay.merchant.home.application.HomeOverview;
import com.korpay.merchant.home.domain.model.HomeSummary;
import com.korpay.merchant.notice.domain.model.Notice;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** GET /api/home/summary 응답 본문(200). 날짜는 ISO(yyyy-MM-dd), 금액은 원 단위 정수. 최근 일반 공지(latestNotice)·카드사 무이자 안내(installmentNotice)는 없으면 응답에서 제외. */
@JsonPropertyOrder({"storeName", "todaySales", "approvalCount", "cancellationCount", "nextDepositAmount", "nextDepositDate", "monthSales", "prepayAvailable", "latestNotice", "installmentNotice"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class HomeSummaryResponse {

	private final String storeName;

	private final long todaySales;

	private final int approvalCount;

	private final int cancellationCount;

	private final long nextDepositAmount;

	private final String nextDepositDate;

	private final long monthSales;

	private final boolean prepayAvailable;

	/** 노출 중인 일반 공지 중 최신 1건 */
	private final @Nullable LatestNotice latestNotice;

	/** 노출 중인 카드사 무이자 할부 안내 중 최신 1건 */
	private final @Nullable LatestNotice installmentNotice;

	public static HomeSummaryResponse from(HomeOverview overview) {
		HomeSummary s = overview.getSummary();
		String nextDepositDate = s.getNextDepositDate().toString();
		LatestNotice latestNotice = LatestNotice.from(overview.getLatestNotice());
		LatestNotice installmentNotice = LatestNotice.from(overview.getInstallmentNotice());
		return HomeSummaryResponse.with()
				.storeName(s.getStoreName())
				.todaySales(s.getTodaySales())
				.approvalCount(s.getApprovalCount())
				.cancellationCount(s.getCancellationCount())
				.nextDepositAmount(s.getNextDepositAmount())
				.nextDepositDate(nextDepositDate)
				.monthSales(s.getMonthSales())
				.prepayAvailable(s.isPrepayAvailable())
				.latestNotice(latestNotice)
				.installmentNotice(installmentNotice)
				.create();
	}

	@JsonPropertyOrder({"id", "title", "date"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class LatestNotice {

		private final String id;

		private final String title;

		private final String date;

		static @Nullable LatestNotice from(@Nullable Notice notice) {
			if (notice == null) {
				return null;
			}
			String date = notice.createdOn().toString();
			return LatestNotice.with()
					.id(notice.getId())
					.title(notice.getTitle())
					.date(date)
					.create();
		}
	}
}
