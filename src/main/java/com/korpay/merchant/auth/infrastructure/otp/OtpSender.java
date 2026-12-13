package com.korpay.merchant.auth.infrastructure.otp;

import com.korpay.merchant.auth.domain.model.OtpChannel;

/** OTP 발송. 운영은 알림톡/SMS/이메일 구현이 필요하다(local 은 로그 출력 구현). */
public interface OtpSender {

	/** 평문 OTP 를 보낸다. destination 은 수신처 원문(휴대폰·이메일)이라 로그에는 마스킹해서만 남긴다 */
	void send(OtpChannel channel, String destination, String code);
}
