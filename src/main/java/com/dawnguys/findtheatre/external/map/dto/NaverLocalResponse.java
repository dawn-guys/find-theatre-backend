package com.dawnguys.findtheatre.external.map.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class NaverLocalResponse {
    private List<NaverLocalItem> items;

    public List<NaverLocalItem> getItems() {
        return items != null ? items : List.of();
    }
}