package com.korpay.merchant.auth.domain.policy;

import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.auth.domain.model.OtpChannel;
import com.korpay.merchant.support.exception.ErrorCode;
import com.korpay.merchant.user.domain.model.LoginType;
import com.korpay.merchant.user.domain.model.User;
import java.util.List;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * 이 사용자가 고른 OTP 수단을 쓸 수 있는지 가른다. 로그인 유형 → 등록된 연락처 기준 수단 → (발송이면) 발송 가능 → 수신처 순.
 * 수단은 요청 DTO 에서 한 번 enum 으로 바꾸고, 알 수 없는 문자열이면 null 로 넘어온다(여기서 OTP_CHANNEL_INVALID).
 */
@UtilityClass
public class OtpChannelPolicy {

	/** ex) 지원하지 않는 loginType → {@code UNSUPPORTED_LOGIN_TYPE}, 연락처 없는 SMS·알 수 없는 값(null) → {@code OTP_CHANNEL_INVALID} */
	public Optional<ErrorCode> checkChannel(User user, @Nullable OtpChannel channel) {
		Optional<LoginType> type = user.loginType();
		if (type.isEmpty()) {
			return Optional.of(AuthErrorCode.UNSUPPORTED_LOGIN_TYPE);
		}
		List<OtpChannel> available = OtpChannel.availableFor(type.orElseThrow(), user);
		if (channel == null || !available.contains(channel)) {
			return Optional.of(AuthErrorCode.OTP_CHANNEL_INVALID);
		}
		return Optional.empty();
	}

	/** ex) TOTP → {@code OTP_CHANNEL_NOT_SENDABLE}, 수신처가 없는 수단 → {@code OTP_CHANNEL_INVALID} */
	public Optional<ErrorCode> checkSendable(User user, @Nullable OtpChannel channel) {
		Optional<ErrorCode> channelRejection = checkChannel(user, channel);
		if (channelRejection.isPresent() || channel == null) {
			return channelRejection;
		}
		if (channel == OtpChannel.TOTP) {
			return Optional.of(AuthErrorCode.OTP_CHANNEL_NOT_SENDABLE);
		}
		if (channel.contactOf(user).isEmpty()) {
			return Optional.of(AuthErrorCode.OTP_CHANNEL_INVALID);
		}
		return Optional.empty();
	}
}
