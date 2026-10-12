package com.dawnguys.findtheatre.external.map;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.dawnguys.findtheatre.external.map.dto.NaverLocalItem;
import com.dawnguys.findtheatre.external.map.dto.NaverLocalResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class NaverLocalSearchClient {

    private final RestClient naverApiHubRestClient;
    private final NaverApiHubProperties properties;
    private final ObjectMapper objectMapper;

    public List<NaverLocalItem> search(String keyword) {
        if (properties.clientId() == null || properties.clientId().isBlank()) {
            log.warn("NAVER_API_HUB 키가 없어 지역 검색을 건너뜁니다.");
            return List.of();
        }
        String body = naverApiHubRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/search/v1/local")
                        .queryParam("query", "{query}")
                        .queryParam("display", 5)
                        .build(keyword))
                .retrieve()
                .body(String.class);

        try {
            NaverLocalResponse response = objectMapper.readValue(body, NaverLocalResponse.class);
            return response != null ? response.getItems() : List.of();
        } catch (JacksonException e) {
            throw new IllegalStateException("지역 검색 응답을 해석하지 못했습니다.", e);
        }
    }
}