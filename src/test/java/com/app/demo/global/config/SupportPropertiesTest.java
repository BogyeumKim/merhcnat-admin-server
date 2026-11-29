package com.app.demo.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** app.support 설정: 카카오톡 채널 주소가 없거나 https://pf.kakao.com/ 이 아니면 기동이 실패한다 */
class SupportPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(SupportProperties.class)
	static class Config {
	}

	@Test
	@DisplayName("https://pf.kakao.com/ 주소는 바인딩된다")
	void validUrl() {
		runner.withPropertyValues("app.support.kakao-channel-url=https://pf.kakao.com/_abc/chat")
				.run(context -> assertThat(context.getBean(SupportProperties.class).kakaoChannelUrl()).isEqualTo("https://pf.kakao.com/_abc/chat"));
	}

	@Test
	@DisplayName("http·다른 도메인·빈 값·누락은 기동 실패")
	void invalidUrlFailsStartup() {
		for (String value : new String[] {"http://pf.kakao.com/_abc/chat", "https://evil.example.com/_abc", "", "https://pf.kakao.com/"}) {
			runner.withPropertyValues("app.support.kakao-channel-url=" + value).run(context -> assertThat(context).hasFailed());
		}
		runner.run(context -> assertThat(context).hasFailed());
	}
}
