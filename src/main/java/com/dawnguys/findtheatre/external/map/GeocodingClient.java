package com.dawnguys.findtheatre.external.map;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.dawnguys.findtheatre.external.map.dto.NaverGeocodeAddress;
import com.dawnguys.findtheatre.external.map.dto.NaverGeocodeResponse;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class GeocodingClient {

    private final RestClient naverMapRestClient;

    /**
     * 주소(도로명/지번)로 좌표를 조회합니다. 일치하는 주소가 여러 건일 수 있습니다.
     */
    public List<NaverGeocodeAddress> geocode(String address) {
        NaverGeocodeResponse response = naverMapRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/map-geocode/v2/geocode")
                        .queryParam("query", address)
                        .build())
                .retrieve()
                .body(NaverGeocodeResponse.class);

        return response != null ? response.getAddresses() : List.of();
    }
}
