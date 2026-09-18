package com.dawnguys.findtheatre.theatre.dto;

import com.dawnguys.findtheatre.theatre.Theatre;
import lombok.Getter;

@Getter
public class TheatreMapResponse {

    private final Long id;

    private final String name;

    private final Double latitude;

    private final Double longitude;

    private TheatreMapResponse(Long id, String name, Double latitude, Double longitude) {
        this.id = id;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public static TheatreMapResponse from(Theatre theatre) {
        return new TheatreMapResponse(theatre.getId(), theatre.getName(), theatre.getLatitude(),
                theatre.getLongitude());
    }
}
