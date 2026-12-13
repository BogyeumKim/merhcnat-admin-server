package com.korpay.merchant.auth.application;

import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.auth.support.ContactMasking;
import com.korpay.merchant.user.domain.model.User;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/** 인증번호를 받을 수 있는 수단 하나. */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ChannelOption {

	private final OtpChannel channel;

	/** 마스킹된 수신처 (예: 010-****-1234, te****@example.com). TOTP 는 null(응답에서 제외) */
	private final @Nullable String destination;

	static ChannelOption of(OtpChannel channel, User user) {
		String destination = channel.contactOf(user).map(contact -> ContactMasking.mask(channel, contact)).orElse(null);
		return new ChannelOption(channel, destination);
	}
}
