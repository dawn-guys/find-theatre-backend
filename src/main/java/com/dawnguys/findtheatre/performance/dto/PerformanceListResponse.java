package com.dawnguys.findtheatre.performance.dto;

import com.dawnguys.findtheatre.performance.Performance;
import java.time.LocalDate;

public record PerformanceListResponse(
        Long id,
        String name,
        String posterUrl,
        String genre,
        String state,
        LocalDate startDate,
        LocalDate endDate) {
    public static PerformanceListResponse from(Performance performance) {
        return new PerformanceListResponse(
                performance.getId(),
                performance.getName(),
                performance.getPosterUrl(),
                performance.getGenre(),
                performance.getState(),
                performance.getStartDate(),
                performance.getEndDate());
    }
}