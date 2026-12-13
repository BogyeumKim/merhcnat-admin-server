package com.korpay.merchant.notification.api.dto;

import com.korpay.merchant.notification.application.ReadAllCommand;
import com.korpay.merchant.notification.domain.model.NotificationCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** 모두 읽음 요청. upToId = 앱이 받은 가장 최신 알림 id(그 알림까지 포함해 읽음 표시) */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Jacksonized
public class ReadAllRequest {

	@Pattern(regexp = "payment|settlement|notice|security")
	private final @Nullable String category;

	@NotBlank
	@Size(max = 18)
	@Pattern(regexp = "[0-9]{1,18}")
	private final String upToId;

	public ReadAllCommand toCommand() {
		return ReadAllCommand.with()
				.category(category == null ? null : NotificationCategory.fromKey(category).orElse(null))
				.upToId(Long.parseLong(upToId))
				.create();
	}
}
