package com.korpay.merchant.auth.application;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 본인 확인 시작 결과: 받을 수 있는 수단(로그인 MFA_REQUIRED 와 같은 목록·마스킹)과 끝내야 하는 시간 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StepUpStartResult {

	private final List<ChannelOption> channels;

	private final long expiresInSeconds;
}
