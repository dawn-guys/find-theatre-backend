package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.map.NaverApiHubProperties;
import com.dawnguys.findtheatre.external.map.NaverMapProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@RequiredArgsConstructor
public class NaverMapClientConfig {

    private final NaverMapProperties naverMapProperties;
    private final NaverApiHubProperties naverApiHubProperties;

    // Firebase 의존성이 Apache HTTP 클라이언트를 추가해도 두 지도 클라이언트는 기존 JDK 요청 팩터리를 쓴다.
    @Bean
    public RestClient naverMapRestClient() {
        return RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory())
                .baseUrl(naverMapProperties.baseUrl())
                .defaultHeader("X-NCP-APIGW-API-KEY-ID", naverMapProperties.clientId())
                .defaultHeader("X-NCP-APIGW-API-KEY", naverMapProperties.clientSecret())
                .build();
    }

    @Bean
    public RestClient naverApiHubRestClient() {
        return RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory())
                .baseUrl(naverApiHubProperties.baseUrl())
                .defaultHeader("X-NCP-APIGW-API-KEY-ID", naverApiHubProperties.clientId())
                .defaultHeader("X-NCP-APIGW-API-KEY", naverApiHubProperties.clientSecret())
                .build();
    }
}
