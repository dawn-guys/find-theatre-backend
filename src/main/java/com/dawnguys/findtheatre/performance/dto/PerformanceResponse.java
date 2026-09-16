package com.dawnguys.findtheatre.performance.dto;

import java.time.LocalDate;

import com.dawnguys.findtheatre.performance.Performance;

import lombok.Getter;

@Getter
public class PerformanceResponse {

    private final Long id;

    private final String name;

    private final String posterUrl;

    private final String genre;

    private final LocalDate startDate;

    private final LocalDate endDate;

    private final String state;

    private PerformanceResponse(Long id, String name, String posterUrl, String genre, LocalDate startDate,
            LocalDate endDate, String state) {
        this.id = id;
        this.name = name;
        this.posterUrl = posterUrl;
        this.genre = genre;
        this.startDate = startDate;
        this.endDate = endDate;
        this.state = state;
    }

    public static PerformanceResponse from(Performance performance) {
        return new PerformanceResponse(performance.getId(), performance.getName(), performance.getPosterUrl(),
                performance.getGenre(), performance.getStartDate(), performance.getEndDate(),
                performance.getState());
    }
}
