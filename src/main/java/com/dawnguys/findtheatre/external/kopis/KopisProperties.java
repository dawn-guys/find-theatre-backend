package com.dawnguys.findtheatre.external.kopis;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "kopis")
public record KopisProperties(String baseUrl, String apiKey) {
}
