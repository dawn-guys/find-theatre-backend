package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.auth.LocalDevAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

	private static final String[] SWAGGER_PATHS = {
			"/swagger-ui/**",
			"/swagger-ui.html",
			"/v3/api-docs/**",
			"/swagger-resources/**"
	};

	private final Environment environment;

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable)
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(SWAGGER_PATHS).permitAll()
						// 예외 발생 시 포워딩되는 /error까지 막히면 실제 상태코드(400 등) 대신 403이 나간다.
						.requestMatchers("/error").permitAll()
						// 공연 조회는 비로그인 사용자도 가능해야 한다.
						.requestMatchers(HttpMethod.GET, "/api/performances/**").permitAll()
						.anyRequest().authenticated());

		// TODO: JWT 인증이 구현되면 LocalDevAuthenticationFilter와 함께 제거
		if (environment.acceptsProfiles(Profiles.of("local"))) {
			http.addFilterBefore(new LocalDevAuthenticationFilter(), AnonymousAuthenticationFilter.class);
		}

		return http.build();
	}
}
