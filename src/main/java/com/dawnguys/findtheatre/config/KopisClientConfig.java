package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.kopis.KopisProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@RequiredArgsConstructor
public class KopisClientConfig {

    // 타임아웃이 없으면 KOPIS가 응답하지 않을 때 무한정 기다려 재시도·백오프로도 넘어가지 못한다.
    // 타임아웃은 ResourceAccessException(RestClientException)으로 나와 KopisApiThrottle의 재시도를 탄다.
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

    private final KopisProperties kopisProperties;

    @Bean
    public RestClient kopisRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);

        return RestClient.builder()
                .baseUrl(kopisProperties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
