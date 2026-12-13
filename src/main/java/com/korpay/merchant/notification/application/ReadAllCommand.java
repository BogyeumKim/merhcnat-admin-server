package com.korpay.merchant.notification.application;

import com.korpay.merchant.notification.domain.model.NotificationCategory;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 모두 읽음: upToId 알림까지(포함) 읽음 표시. category 가 null 이면 전체 종류 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ReadAllCommand {

	private final @Nullable NotificationCategory category;

	private final long upToId;
}
