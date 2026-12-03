package com.app.demo.auth.domain;

import java.util.OptionalLong;

/** TOTP(RFC 6238) 검증. */
public interface TotpVerifier {

	/** 시계 오차 ±1 step 허용. 일치한 time-step(재사용 방지용), 불일치면 empty */
	OptionalLong verify(String base32Secret, String code);
}
