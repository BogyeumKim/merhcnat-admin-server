package com.app.demo.auth.infrastructure;

import com.app.demo.auth.domain.ContactMasking;
import com.app.demo.auth.domain.OtpChannel;
import com.app.demo.auth.domain.OtpSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 로컬 개발용: 실제 발송 대신 서버 콘솔 로그로 OTP 를 확인한다(수신처는 마스킹).
 * local 프로필에서만 등록된다. 운영에서 실제 발송 구현(알림톡/SMS, Outlook 메일)이 없으면 OtpSender 빈이 없어 기동이 실패한다
 * (OTP 코드가 운영 로그에 남는 일을 막는다).
 */
@Component
@Profile("local")
@Slf4j
class LoggingOtpSender implements OtpSender {

	@Override
	public void send(OtpChannel channel, String destination, String code) {
		log.warn("[DEV OTP] channel={} to={} code={}", channel, ContactMasking.mask(channel, destination), code);
	}
}
