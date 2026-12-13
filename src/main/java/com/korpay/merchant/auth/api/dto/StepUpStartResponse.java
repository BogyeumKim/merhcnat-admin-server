package com.korpay.merchant.auth.api.dto;

import com.korpay.merchant.auth.application.ChannelOption;
import com.korpay.merchant.auth.application.StepUpStartResult;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 본인 확인 시작(200) 본문: 받을 수 있는 수단과 본인 확인을 끝내야 하는 시간(초) */
@JsonPropertyOrder({"channels", "expiresInSeconds"})
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StepUpStartResponse {

	/** 사용 가능한 수단과 마스킹된 수신처(로그인 MFA_REQUIRED 와 같은 목록). 연락처가 없으면 빈 배열 */
	private final List<Channel> channels;

	private final long expiresInSeconds;

	public static StepUpStartResponse from(StepUpStartResult r) {
		List<Channel> channels = r.getChannels().stream().map(Channel::from).toList();
		return StepUpStartResponse.with()
				.channels(channels)
				.expiresInSeconds(r.getExpiresInSeconds())
				.create();
	}

	/** 인증 수단 하나 */
	@JsonPropertyOrder({"channel", "destination"})
	@Getter
	@Builder(builderMethodName = "with", buildMethodName = "create")
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static class Channel {

		/** KAKAO | SMS | EMAIL */
		private final String channel;

		/** 마스킹된 수신처(로그인 MFA_REQUIRED 의 channels[].destination 과 같은 이름·형식) */
		private final String destination;

		static Channel from(ChannelOption option) {
			String channel = option.getChannel().name();
			String destination = Objects.requireNonNull(option.getDestination()); // MESSAGE 수단은 연락처가 있을 때만 목록에 오른다
			return Channel.with()
					.channel(channel)
					.destination(destination)
					.create();
		}
	}
}
