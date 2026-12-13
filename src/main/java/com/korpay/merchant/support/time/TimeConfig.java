package com.korpay.merchant.support.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 현재 시각의 단일 출처. 코드에서는 now() 대신 주입받은 Clock 을 써서 테스트에서 시간을 고정할 수 있게 한다.
 * 시간대는 설정 한 곳(app.time-zone)에서 정하고, DB 접속 URL 의 serverTimezone 도 같은 값을 쓴다.
 */
@Configuration
public class TimeConfig {

	@Bean
	public Clock clock(AppProperties appProperties) {
		return Clock.system(appProperties.getTimeZone());
	}
}
