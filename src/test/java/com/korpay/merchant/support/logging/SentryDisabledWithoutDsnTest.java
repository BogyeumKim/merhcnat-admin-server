package com.korpay.merchant.support.logging;

import static org.assertj.core.api.Assertions.assertThat;

import io.sentry.IScopes;
import io.sentry.spring.boot4.SentryLogbackInitializer;
import io.sentry.spring.boot4.SentryProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * SENTRY_DSN(sentry.dsn)이 없으면 Sentry 자동 구성이 통째로 꺼진다: 초기화(Sentry.init)·Logback 연동(SentryAppender 등록)·
 * 예외 리졸버·요청 필터가 모두 없어 아무것도 보내지 않는다.
 */
@ActiveProfiles("local")
@SpringBootTest
class SentryDisabledWithoutDsnTest {

	@Autowired
	ApplicationContext context;

	@Test
	@DisplayName("DSN 이 없으면 Sentry 빈(설정·허브·Logback 초기화)이 하나도 없다")
	void disabledWithoutDsn() {
		assertThat(context.getBeanNamesForType(SentryProperties.class)).isEmpty();
		assertThat(context.getBeanNamesForType(IScopes.class)).isEmpty();
		assertThat(context.getBeanNamesForType(SentryLogbackInitializer.class)).isEmpty();
	}
}
