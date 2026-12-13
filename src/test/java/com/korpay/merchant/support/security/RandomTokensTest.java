package com.korpay.merchant.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RandomTokensTest {

	@Test
	void base64UrlOf256BitsWithoutPadding() {
		String token = RandomTokens.newToken();

		assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");
	}

	@Test
	void tokensDoNotRepeat() {
		Set<String> tokens = new HashSet<>();
		for (int i = 0; i < 1000; i++) {
			tokens.add(RandomTokens.newToken());
		}

		assertThat(tokens).hasSize(1000);
	}
}
