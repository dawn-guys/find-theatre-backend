package com.dawnguys.findtheatre.external.map;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "naver-map")
public record NaverMapProperties(String baseUrl, String clientId, String clientSecret) {
}
