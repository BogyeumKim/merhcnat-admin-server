package com.korpay.merchant;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("local") // DB·Redis 접속 정보와 테스트용 비밀 값은 application-local.yaml 에 있다
@SpringBootTest
class MerchantServerApplicationTests {

	@Test
	void contextLoads() {
	}

}
