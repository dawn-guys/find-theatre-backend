package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.map.NaverApiHubProperties;
import com.dawnguys.findtheatre.external.map.NaverMapProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@RequiredArgsConstructor
public class NaverMapClientConfig {

    private final NaverMapProperties naverMapProperties;
    private final NaverApiHubProperties naverApiHubProperties;

    @Bean
    public RestClient naverMapRestClient() {
        return RestClient.builder()
                .baseUrl(naverMapProperties.baseUrl())
                .defaultHeader("X-NCP-APIGW-API-KEY-ID", naverMapProperties.clientId())
                .defaultHeader("X-NCP-APIGW-API-KEY", naverMapProperties.clientSecret())
                .build();
    }

    @Bean
    public RestClient naverApiHubRestClient() {
        return RestClient.builder()
                .baseUrl(naverApiHubProperties.baseUrl())
                .defaultHeader("X-NCP-APIGW-API-KEY-ID", naverApiHubProperties.clientId())
                .defaultHeader("X-NCP-APIGW-API-KEY", naverApiHubProperties.clientSecret())
                .build();
    }
}
