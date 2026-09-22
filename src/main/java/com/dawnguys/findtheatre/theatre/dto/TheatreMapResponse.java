package com.dawnguys.findtheatre.theatre.dto;

import java.util.List;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.theatre.Theatre;
import lombok.Getter;

@Getter
public class TheatreMapResponse {

    private final Long id;

    private final String name;

    private final Double latitude;

    private final Double longitude;

    private final int performanceCount;

    private final boolean isNearest;


    private TheatreMapResponse(Long id, String name, Double latitude, Double longitude, int performanceCount, boolean isNearest) {
        this.id = id;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.performanceCount = performanceCount;
        this.isNearest = isNearest;
    }

    public static TheatreMapResponse of(Theatre theatre, List<Performance> performances, boolean isNearest) {
        return new TheatreMapResponse(theatre.getId(), theatre.getName(), theatre.getLatitude(),
                theatre.getLongitude(), performances.size(), isNearest);
    }
}
