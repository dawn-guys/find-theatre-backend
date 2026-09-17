package com.dawnguys.findtheatre.external.map.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class NaverGeocodeResponse {

    private String status;

    private List<NaverGeocodeAddress> addresses;

    public List<NaverGeocodeAddress> getAddresses() {
        return addresses != null ? addresses : List.of();
    }
}
