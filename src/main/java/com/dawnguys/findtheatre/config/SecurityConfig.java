package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.JwtAuthenticationEntryPoint;
import com.dawnguys.findtheatre.auth.JwtAuthenticationFilter;
import com.dawnguys.findtheatre.auth.JwtTokenProvider;
import com.dawnguys.findtheatre.auth.oauth.CustomOAuth2UserService;
import com.dawnguys.findtheatre.auth.oauth.OAuth2LoginFailureHandler;
import com.dawnguys.findtheatre.auth.oauth.OAuth2LoginSuccessHandler;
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

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

        private final JwtTokenProvider jwtTokenProvider;
        private final AuthService authService;
        private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
        private final CustomOAuth2UserService customOAuth2UserService;
        private final OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler;
        private final OAuth2LoginFailureHandler oAuth2LoginFailureHandler;

        private static final String[] SWAGGER_PATHS = {
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**",
                        "/swagger-resources/**"
        };

        private static final String[] PUBLIC_PATHS = {
                        "/api/auth/login",
                        "/api/auth/refresh",
                        "/api/auth/oauth/exchange",
                        "/api/users/signup",
                        "/api/users/password/reset",
                        "/api/email/send",
                        "/api/email/verify"
        };

        // 로그인 여부와 무관하게 누구나 볼 수 있어야하는 공개 조회 API.
        private static final String[] PUBLIC_API_PATHS = {
                        "/api/theatres/**"
        };

        // OAuth2 로그인 플로우 자체(리다이렉트, 콜백)는 인증 전 단계라 공개되어야 한다.
        private static final String[] OAUTH2_PATHS = {
                        "/oauth2/**",
                        "/login/oauth2/**"
        };

        @Bean
        public static PasswordEncoder passwordEncoder() {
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
                                                .requestMatchers(PUBLIC_PATHS).permitAll()
                                                .requestMatchers(PUBLIC_API_PATHS).permitAll()
                                                .requestMatchers(OAUTH2_PATHS).permitAll()
                                                // 공연 조회는 비로그인 사용자도 가능해야 한다.
                                                .requestMatchers(HttpMethod.GET, "/api/performances/**").permitAll()
                                                .anyRequest().authenticated())
                                .exceptionHandling(exception -> exception
                                                .authenticationEntryPoint(jwtAuthenticationEntryPoint))
                                .oauth2Login(oauth2 -> oauth2
                                                .userInfoEndpoint(userInfo -> userInfo
                                                                .userService(customOAuth2UserService))
                                                .successHandler(oAuth2LoginSuccessHandler)
                                                .failureHandler(oAuth2LoginFailureHandler))
                                .addFilterBefore(
                                                new JwtAuthenticationFilter(jwtTokenProvider, authService),
                                                UsernamePasswordAuthenticationFilter.class);

                return http.build();
        }
}