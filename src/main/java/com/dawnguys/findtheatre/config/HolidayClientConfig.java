package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.holiday.HolidayApiProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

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

        return RestClient.builder()
                .baseUrl(holidayApiProperties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
