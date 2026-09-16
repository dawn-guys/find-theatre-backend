package com.dawnguys.findtheatre.external.map.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class NaverGeocodeAddress {

    private String roadAddress;

    private String jibunAddress;

    private String x;

    private String y;
}
