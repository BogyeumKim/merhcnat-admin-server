package com.korpay.merchant.auth.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.auth.domain.model.BiometricChallenge;
import com.korpay.merchant.auth.domain.model.BiometricPurpose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

/** Redis 에 저장하는 생체 챌린지 JSON: 앱의 JsonMapper 로 왕복하고, 필드가 추가되기 전 형식도 읽힌다(배포 직후 TTL 동안 남은 챌린지) */
@ActiveProfiles("local")
@SpringBootTest
class BiometricChallengeJsonTest {

	@Autowired
	JsonMapper jsonMapper;

	@Test
	@DisplayName("enrolledKeyId 가 없던 이전 형식은 null 로 읽힌다(키가 있는 사용자의 등록은 발급 때 키 ID 불일치로 거절)")
	void readsFormatWithoutEnrolledKeyId() {
		String previous = """
				{"challengeId":"c1","purpose":"ENROLL","deviceIdHash":"h","userId":"u","sessionJti":"j","issuedAt":1}""";

		BiometricChallenge challenge = jsonMapper.readValue(previous, BiometricChallenge.class);

		assertThat(challenge.getPurpose()).isEqualTo(BiometricPurpose.ENROLL);
		assertThat(challenge.getEnrolledKeyId()).isNull();
	}

	@Test
	@DisplayName("발급 때 키 ID 를 포함해 왕복한다")
	void roundTrips() {
		BiometricChallenge challenge = BiometricChallenge.with()
				.challengeId("c1")
				.purpose(BiometricPurpose.ENROLL)
				.deviceIdHash("h")
				.userId("u")
				.sessionJti("j")
				.issuedAt(1)
				.enrolledKeyId("key-id")
				.create();

		assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(challenge), BiometricChallenge.class)).usingRecursiveComparison().isEqualTo(challenge);
	}
}
