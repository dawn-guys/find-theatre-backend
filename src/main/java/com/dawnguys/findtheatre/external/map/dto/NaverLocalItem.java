package com.dawnguys.findtheatre.external.map.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class NaverLocalItem {
    private String title;
    private String category;
    private String address;
    private String roadAddress;
    private String mapx;   // 경도
    private String mapy;   // 위도
}