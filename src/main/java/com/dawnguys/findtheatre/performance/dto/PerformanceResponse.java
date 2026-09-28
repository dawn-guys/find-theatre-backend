package com.dawnguys.findtheatre.performance.dto;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.performance.TicketingSite;
import com.dawnguys.findtheatre.theatre.Theatre;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public record PerformanceResponse(
        Long id,
        String name,
        String posterUrl,
        String genre,
        PerformanceStatus state,
        LocalDate startDate,
        LocalDate endDate,
        boolean openRun,
        List<String> introImageUrls,
        String showTimeGuidance,
        String ageLimit,
        List<String> cast,
        List<TicketingSiteInfo> ticketingSites,
        TheatreInfo theatre,
        boolean isWished) {
    public static PerformanceResponse of(Performance performance, boolean isWished) {
        boolean openRun = performance.isOpenRun();
        return new PerformanceResponse(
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
                performance.getIntroImageUrls() == null
                        ? List.of()
                        : new ArrayList<>(performance.getIntroImageUrls()),
                performance.getShowTimeGuidance(),
                performance.getAgeLimit(),
                parseCast(performance.getCast()),
                performance.getTicketingSites().stream()
                        .map(TicketingSiteInfo::from)
                        .toList(),
                TheatreInfo.from(performance.getTheatre()),
                isWished);
    }

    private static List<String> parseCast(String cast) {
        if (cast == null || cast.isBlank()) {
            return List.of();
        }
        return Arrays.stream(cast.split(","))
                .map(String::trim)
                .map(name -> name.endsWith("등") ? name.substring(0, name.length() - 1).trim() : name)
                .filter(name -> !name.isBlank())
                .toList();
    }

    public record TicketingSiteInfo(String name, String url) {
        public static TicketingSiteInfo from(TicketingSite site) {
            return new TicketingSiteInfo(site.getName(), site.getUrl());
        }
    }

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
}