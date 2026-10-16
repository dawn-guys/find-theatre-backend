package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.JwtAccessDeniedHandler;
import com.dawnguys.findtheatre.auth.JwtAuthenticationEntryPoint;
import com.dawnguys.findtheatre.auth.JwtAuthenticationFilter;
import com.dawnguys.findtheatre.auth.JwtTokenProvider;
import com.dawnguys.findtheatre.auth.oauth.CustomOAuth2UserService;
import com.dawnguys.findtheatre.auth.oauth.OAuth2LoginFailureHandler;
import com.dawnguys.findtheatre.auth.oauth.OAuth2LoginSuccessHandler;
import com.dawnguys.findtheatre.auth.oauth.PkceAuthorizationRequestResolver;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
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
        private final AuthService authService;
        private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
        private final JwtAccessDeniedHandler jwtAccessDeniedHandler;
        private final CustomOAuth2UserService customOAuth2UserService;
        private final OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler;
        private final OAuth2LoginFailureHandler oAuth2LoginFailureHandler;
        private final ClientRegistrationRepository clientRegistrationRepository;

        // 환경(로컬/운영)마다 프론트 주소가 다르므로, 코드에 직접 적지 않고
        // app.cors.allowed-origins(환경변수 APP_CORS_ALLOWED_ORIGINS, 쉼표로 여러 개)에서 읽어온다.
        @Value("${app.cors.allowed-origins}")
        private String allowedOrigins;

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
                        "/api/auth/oauth/error",
                        "/api/users/signup",
                        "/api/users/password/reset",
                        "/api/email/send",
                        "/api/email/verify"
        };

        // 로그인 여부와 무관하게 누구나 볼 수 있어야하는 공개 조회 API.
        private static final String[] PUBLIC_API_PATHS = {
                        "/api/theatres/**",
                        "/api/holidays"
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

        // 프론트 주소는 환경별 설정 파일에서 주입받는다. "*"로 전체 허용하면
        // Authorization 헤더가 실린 요청까지 아무 출처에서나 허용하게 되어 위험하다.
        @Bean
        public CorsConfigurationSource corsConfigurationSource() {
                CorsConfiguration configuration = new CorsConfiguration();
                // 여러 주소를 쉼표로 구분해 넣을 때("a.com, b.com") 공백이 남으면
                // 그 주소만 조용히 CORS가 막힐 수 있어 trim으로 제거한다.
                configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                                .map(String::trim)
                                .toList());
                configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE"));
                configuration.setAllowedHeaders(List.of("*"));
                configuration.setAllowCredentials(true);

                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
                source.registerCorsConfiguration("/**", configuration);
                return source;
        }

        /**
         * 브라우저에 카카오/구글 세션이 이미 남아있으면, authorize 요청에 아무 파라미터도 없을 경우
         * 계정 선택 화면 없이 그 세션의 계정으로 곧장 로그인돼버린다(사용자 입장에선 "자동 로그인"처럼 보임).
         * registrationId별로 prompt를 강제해 매번 계정 선택/재인증을 요구한다.
         * - kakao: prompt=login (항상 재로그인)
         * - google: prompt=select_account (항상 계정 선택)
         */
        @Bean
        public OAuth2AuthorizationRequestResolver authorizationRequestResolver() {
                DefaultOAuth2AuthorizationRequestResolver resolver = new DefaultOAuth2AuthorizationRequestResolver(
                                clientRegistrationRepository, "/oauth2/authorization");
                resolver.setAuthorizationRequestCustomizer(builder -> builder
                                .attributes(attrs -> {
                                        String registrationId = (String) attrs
                                                        .get(OAuth2ParameterNames.REGISTRATION_ID);
                                        String prompt = "kakao".equals(registrationId) ? "login" : "select_account";
                                        builder.additionalParameters(params -> params.put("prompt", prompt));
                                }));
                return new PkceAuthorizationRequestResolver(resolver);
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
                                                .requestMatchers(OAUTH2_PATHS).permitAll()
                                                // 공연 조회는 비로그인 사용자도 가능해야 한다.
                                                .requestMatchers(HttpMethod.GET, "/api/performances/**").permitAll()
                                                // 서버 상태 확인(외부 감시·배포 판정)과 지표(서버 안의 수집 프로그램). 서버에서는 Caddy가
                                                // health를 감시 계정으로만 열고 지표는 외부에 열지 않는다. 다른 Actuator 경로는 공개하지 않는다.
                                                .requestMatchers(HttpMethod.GET, "/actuator/health",
                                                                "/actuator/prometheus")
                                                .permitAll()
                                                // 외부 감시(UptimeRobot)는 기본으로 HEAD 요청을 보낸다. 본문 없이응답 코드로 판정한다.
                                                .requestMatchers(HttpMethod.HEAD, "/actuator/health").permitAll()
                                                .anyRequest().authenticated())
                                // 401·403은 필터 단계에서 끝나 @RestControllerAdvice를 타지 않는다. 두 핸들러가
                                // RFC 9457 본문을 직접 쓰므로, 둘 다 등록해야 에러 형식이 통일된다.
                                .exceptionHandling(exception -> exception
                                                .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                                                .accessDeniedHandler(jwtAccessDeniedHandler))
                                .oauth2Login(oauth2 -> oauth2
                                                .authorizationEndpoint(endpoint -> endpoint
                                                                .authorizationRequestResolver(
                                                                                authorizationRequestResolver()))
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