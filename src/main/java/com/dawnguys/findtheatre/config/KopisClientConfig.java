package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.kopis.KopisProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@RequiredArgsConstructor
public class KopisClientConfig {

    private final KopisProperties kopisProperties;

    @Bean
    public RestClient kopisRestClient() {
        return RestClient.builder()
                .baseUrl(kopisProperties.baseUrl())
                .build();
    }
}
