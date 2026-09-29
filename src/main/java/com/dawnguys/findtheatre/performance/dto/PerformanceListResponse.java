package com.dawnguys.findtheatre.performance.dto;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.LocalDate;

public record PerformanceListResponse(
                Long id,
                String name,
                String posterUrl,
                String genre,
                PerformanceStatus state,
                LocalDate startDate,
                LocalDate endDate,
                boolean openRun,
                TheatreInfo theatre) {
        public static PerformanceListResponse from(Performance performance) {
                boolean openRun = performance.isOpenRun();
                return new PerformanceListResponse(
                                performance.getId(),
                                performance.getName(),
                                performance.getPosterUrl(),
                                performance.getGenre(),
                                PerformanceStatus.of(
                                                performance.getStartDate(),
                                                performance.getEndDate(),
                                                openRun,
                                                PerformanceStatus.today()),
                                performance.getStartDate(),
                                performance.getEndDate(),
                                openRun,
                                TheatreInfo.from(performance.getTheatre()));
        }
}