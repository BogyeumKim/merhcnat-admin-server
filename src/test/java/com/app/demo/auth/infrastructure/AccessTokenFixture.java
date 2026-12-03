package com.app.demo.auth.infrastructure;

import com.app.demo.auth.config.JwtProperties;
import com.app.demo.auth.domain.AccessToken;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import lombok.experimental.UtilityClass;

/** API 테스트용: 지정한 시각에 발급된(iat) Access-Token. 서버와 같은 서명 키(JwtProperties)를 쓴다 */
@UtilityClass
public class AccessTokenFixture {

	public AccessToken issuedAt(JwtProperties props, Instant issuedAt, String userId, int userType, String deviceIdHash) {
		return new JwtTokenProvider(props, Clock.fixed(issuedAt, ZoneOffset.UTC)).createAccessToken(userId, userType, deviceIdHash);
	}
}
