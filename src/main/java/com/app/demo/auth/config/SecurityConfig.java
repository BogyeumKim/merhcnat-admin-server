package com.app.demo.auth.config;

import com.app.demo.auth.application.SessionService;
import com.app.demo.auth.domain.TokenProvider;
import com.app.demo.auth.infrastructure.JwtAuthFilter;
import com.app.demo.global.security.SecurityErrorHandler;
import com.app.demo.global.security.UserRole;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 보안 기본 규칙(무상태: JWT + Redis 로그인 세션). 컨트롤러는 이보다 좁은 예외만 {@code @PreAuthorize} 로 적는다.
 * <ul>
 *   <li>/api/auth/**·/actuator/health: 공개(로그아웃은 세션 저장소 장애면 503)</li>
 *   <li>/api/users/me/**·/api/devices/me: 로그인만(역할 무관)</li>
 *   <li>그 외 업무 API: 업무 역할(user_type 0·1·2·3·4·5·9) 필요, 없으면 403 FORBIDDEN</li>
 * </ul>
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
						// /error 내부 전달은 허용(원래 요청이 이미 인증을 거쳤고, 405·400 등이 실제 status 로 나가게). 직접 호출은 인증 필요
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						// 로그아웃: 토큰이 없거나 무효여도 200(멱등), 단 Redis 장애면 503 SESSION_STORE_UNAVAILABLE(JWT 필터가 남긴 사유)
						.requestMatchers(HttpMethod.POST, "/api/auth/logout")
								.access((authentication, context) -> new AuthorizationDecision(!SecurityErrorHandler.isSessionStoreUnavailable(context.getRequest())))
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
