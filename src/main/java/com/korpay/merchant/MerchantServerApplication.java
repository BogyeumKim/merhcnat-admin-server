package com.korpay.merchant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * 진입점. 기능별 패키지(DDD, 헥사고날 미사용 — CODING_GUIDE.md 2절):
 * <pre>
 * support/           여러 기능이 쓰는 범용 코드: api(실패 응답) · exception · security · logging · crypto · persistence · time · web
 * auth/ user/ merchant/ notice/ notification/ home/ appstatus/   기능(맥락)
 *
 * 각 기능 내부(쓰는 폴더만 둔다):
 *   api/ · api/dto/             컨트롤러 · 요청·응답 DTO
 *   application/                유스케이스 서비스, Command/Result, 설정 프로퍼티
 *   domain/model · policy · repository · exception   모델·값·enum · 순수 판정 · 저장소 인터페이스 · ErrorCode
 *   infrastructure/persistence/{entity,mapper}       DB(저장소 구현은 persistence 바로 아래)
 *   infrastructure/&lt;자원&gt;/      DB 아닌 자원(redis·jwt·otp 등)
 *   support/                    한 기능 안 여러 계층이 쓰는 코드
 * </pre>
 * 의존 방향: api → application → domain ← infrastructure
 *
 * <p>인증은 JWT 필터(Access-Token + Redis 세션)만 쓰고 폼·Basic 로그인이 없으므로, Boot 가 기본으로 만드는 메모리 사용자(user + 무작위
 * 비밀번호, 기동 로그에 비밀번호 출력)를 만들지 않도록 UserDetailsServiceAutoConfiguration 을 끈다.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class MerchantServerApplication {

	public static void main(String[] args) {
		SpringApplication.run(MerchantServerApplication.class, args);
	}

}
