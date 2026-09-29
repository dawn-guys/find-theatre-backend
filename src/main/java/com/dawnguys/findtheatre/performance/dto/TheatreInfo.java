package com.dawnguys.findtheatre.performance.dto;

import com.dawnguys.findtheatre.theatre.Theatre;

public record TheatreInfo(String name, String address, Double latitude, Double longitude, String telno,
        String websiteUrl) {
    public static TheatreInfo from(Theatre theatre) {
        return new TheatreInfo(
                theatre.getName(),
                theatre.getAddress(),
                theatre.getLatitude(),
                theatre.getLongitude(),
                theatre.getTelno(),
                theatre.getWebsiteUrl());
    }
}