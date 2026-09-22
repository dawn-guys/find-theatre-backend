package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.auth.JwtAuthenticationEntryPoint;
import com.dawnguys.findtheatre.auth.JwtAuthenticationFilter;
import com.dawnguys.findtheatre.auth.JwtTokenProvider;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

	private final JwtTokenProvider jwtTokenProvider;
	private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

	private static final String[] SWAGGER_PATHS = {
			"/swagger-ui/**",
			"/swagger-ui.html",
			"/v3/api-docs/**",
			"/swagger-resources/**"
	};

	private static final String[] PUBLIC_PATHS = {
			"/api/auth/login",
			"/api/auth/refresh",
			"/api/users/signup",
			"/api/users/password/reset",
			"/api/email/send",
			"/api/email/verify"
	};

	// 로그인 여부와 무관하게 누구나 볼 수 있어야 하는 공개 조회 API.
	private static final String[] PUBLIC_API_PATHS = {
			"/api/theatres/**"
	};

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	// 프론트 개발 서버 주소만 명시적으로 허용한다. "*"로 전체 허용하면
	// Authorization 헤더가 실린 요청까지 아무 출처에서나 허용하게 되어 위험하다.
	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration configuration = new CorsConfiguration();
		configuration.setAllowedOrigins(List.of("http://localhost:3000"));
		configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE"));
		configuration.setAllowedHeaders(List.of("*"));
		configuration.setAllowCredentials(true);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable)
				.cors(cors -> cors.configurationSource(corsConfigurationSource()))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(SWAGGER_PATHS).permitAll()
						// 예외 발생 시 포워딩되는 /error까지 막히면 실제 상태코드(400 등)대신 403이 나간다.
						.requestMatchers("/error").permitAll()
						.requestMatchers(PUBLIC_PATHS).permitAll()
						.requestMatchers(PUBLIC_API_PATHS).permitAll()
						// 공연 조회는 비로그인 사용자도 가능해야 한다.
						.requestMatchers(HttpMethod.GET, "/api/performances/**").permitAll()
						.anyRequest().authenticated())
				.exceptionHandling(exception -> exception
						.authenticationEntryPoint(jwtAuthenticationEntryPoint))
				.addFilterBefore(
						new JwtAuthenticationFilter(jwtTokenProvider),
						UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}
}