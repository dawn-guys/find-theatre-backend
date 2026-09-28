package com.dawnguys.findtheatre.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    // Spring Security의 필터 체인보다도 먼저 실행되도록 최우선 순위로 등록한다.
    // RemoteIpValve는 서블릿 컨테이너(Tomcat) 레벨에서 이미 실행이 끝난 뒤이므로,
    // 여기서 request.getRemoteAddr()를 봤을 때는 항상 RemoteIpValve가 계산한 값이다.
    @Bean
    public FilterRegistrationBean<ClientIpValidationFilter> clientIpValidationFilter(ObjectMapper objectMapper) {
        FilterRegistrationBean<ClientIpValidationFilter> registration = new FilterRegistrationBean<>(
                new ClientIpValidationFilter(objectMapper));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        return registration;
    }
}