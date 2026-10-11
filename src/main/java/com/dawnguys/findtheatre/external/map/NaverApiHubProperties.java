package com.dawnguys.findtheatre.external.map;

import org.springframework.boot.context.properties.ConfigurationProperties;


    @ConfigurationProperties(prefix = "naver-api-hub")
public record NaverApiHubProperties(String baseUrl, String clientId, String clientSecret) {
}
    

