package com.app.demo.auth.config;

import com.app.demo.auth.application.SessionService;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.auth.infrastructure.JwtAuthFilter;
import com.app.demo.global.security.SecurityErrorHandler;
import com.app.demo.global.security.UserRole;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 보안 설정: 무상태(JWT + Redis 로그인 세션).
 * <ul>
 *   <li>로그인 단계(/api/auth/**)·헬스체크(/actuator/health): 공개</li>
 *   <li>계정 자체 관리(/api/users/me/**, /api/devices/me): 로그인만 하면 된다(역할 무관)</li>
 *   <li>그 외 업무 API 전체: 업무 역할(user_type 0·1·2·3·4·5·9) 중 하나 필요. 역할이 없으면(10·미정의) 403 FORBIDDEN</li>
 * </ul>
 * 컨트롤러는 이 기본 규칙보다 좁은 예외만 {@code @PreAuthorize("hasAnyRole('CO_NO', 'MID')")} 로 적는다.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http, TokenProvider tokens, SessionService sessions,
			SecurityErrorHandler securityErrorHandler)
			throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable) // 쿠키 세션을 쓰지 않는 API 서버
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(e -> e
						.authenticationEntryPoint(securityErrorHandler) // 토큰 없음/무효 → 401 ErrorResponse
						.accessDeniedHandler(securityErrorHandler))     // 권한 없음 → 403 ErrorResponse
				.authorizeHttpRequests(a -> a
						// 오류 페이지(/error) 내부 전달은 허용: 원래 요청이 이미 인증 검사를 거쳤고, 그래야 405/400 등이 실제 status 로 나간다.
						// (/error 를 직접 호출하는 REQUEST 는 여전히 인증이 필요하다)
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers("/api/auth/**").permitAll() // 로그인/OTP 단계
						.requestMatchers("/actuator/health", "/actuator/health/**").permitAll() // LB·k8s 헬스체크(상세 비노출)
						.requestMatchers("/api/users/me/**", "/api/devices/me").authenticated() // 계정 자체 관리: 역할 무관
						.anyRequest().hasAnyRole(UserRole.allNames())) // 업무 API 전체 = 0·1·2·3·4·5·9, 예외는 컨트롤러 @PreAuthorize
				.addFilterBefore(new JwtAuthFilter(tokens, sessions), UsernamePasswordAuthenticationFilter.class)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable);
		return http.build();
	}
}
