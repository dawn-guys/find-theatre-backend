package com.dawnguys.findtheatre.theatre.dto;

import java.util.List;

public record TheatreSearchResponse(
    String type,
    List<TheatreMapResponse> theatres,
    Double lat,
    Double lng) {

    public static TheatreSearchResponse theatres(List<TheatreMapResponse> theatres) {
        return new TheatreSearchResponse("THEATRES", theatres, null, null);
    }

    public static  TheatreSearchResponse location(Double lat, Double lng) {
        return new TheatreSearchResponse("LOCATION", null, lat, lng);
    }
}
