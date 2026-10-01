package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.holiday.HolidayApiProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

@Configuration
@RequiredArgsConstructor
public class HolidayClientConfig {

    // 사용자 요청 중에 부르는 API라 오래 기다리지 않는다.
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final HolidayApiProperties holidayApiProperties;

    @Bean
    public RestClient holidayRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);

        // 인증키에 들어 있는 +, /, = 를 기본 모드(URI_COMPONENT)는 인코딩하지 않아 '+'가 공백으로 읽힌다.
        // 쿼리 값을 모두 인코딩하도록 VALUES_ONLY를 쓴다.
        DefaultUriBuilderFactory uriBuilderFactory = new DefaultUriBuilderFactory(holidayApiProperties.baseUrl());
        uriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.VALUES_ONLY);

        return RestClient.builder()
                .uriBuilderFactory(uriBuilderFactory)
                .requestFactory(requestFactory)
                .build();
    }
}
