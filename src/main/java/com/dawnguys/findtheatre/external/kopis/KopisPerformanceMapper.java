package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisRelate;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.TicketingSite;
import com.dawnguys.findtheatre.theatre.Theatre;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class KopisPerformanceMapper {

    private static final DateTimeFormatter KOPIS_DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final DateTimeFormatter KOPIS_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // KOPIS genrenm(장르 소분류) -> 서비스 카테고리. 매핑에 없는 값(무용/서커스·마술/복합 등)은 전부 "기타"로 묶는다.
    private static final Map<String, String> GENRE_CATEGORIES = Map.of(
            "연극", "연극",
            "뮤지컬", "뮤지컬",
            "대중음악", "콘서트",
            "서양음악(클래식)", "클래식·국악",
            "한국음악(국악)", "클래식·국악");
    private static final String DEFAULT_GENRE_CATEGORY = "기타";

    private KopisPerformanceMapper() {
    }

    public static Performance toEntity(KopisPerformanceDetailItem item, Theatre theatre) {
        return Performance.builder()
                .kopisId(item.getMt20id())
                .name(blankToNull(item.getTitle()))
                .ageLimit(blankToNull(item.getAgeLimit()))
                .runtime(blankToNull(item.getRuntime()))
                .synopsis(blankToNull(item.getSynopsis()))
                .genre(toGenreCategory(item.getGenre()))
                .forChildren(yn(item.getForChildren()))
                .startDate(parseDate(item.getStartDate()))
                .endDate(parseDate(item.getEndDate()))
                .posterUrl(blankToNull(item.getPosterUrl()))
                .area(blankToNull(item.getArea()))
                .openRun(yn(item.getOpenRun()))
                .state(blankToNull(item.getState()))
                .cast(blankToNull(item.getCast()))
                .ticketPrice(blankToNull(item.getTicketPrice()))
                .visit(yn(item.getVisit()))
                .daehakro(yn(item.getDaehakro()))
                .festival(yn(item.getFestival()))
                .musical(isMusical(item))
                .kopisRegisteredAt(parseDateTime(item.getRegisteredAt()))
                .kopisUpdatedAt(parseDateTime(item.getUpdatedAt()))
                .showTimeGuidance(blankToNull(item.getShowTimeGuidance()))
                .theatre(theatre)
                .introImageUrls(item.getIntroImageUrls())
                .ticketingSites(toTicketingSites(item.getRelates()))
                .build();
    }

    private static String toGenreCategory(String genrenm) {
        String trimmed = blankToNull(genrenm);
        if (trimmed == null) {
            return null;
        }
        return GENRE_CATEGORIES.getOrDefault(trimmed, DEFAULT_GENRE_CATEGORY);
    }

    private static Boolean isMusical(KopisPerformanceDetailItem item) {
        Boolean license = yn(item.getMusicalLicense());
        Boolean create = yn(item.getMusicalCreate());
        if (license == null && create == null) {
            return null;
        }
        return Boolean.TRUE.equals(license) || Boolean.TRUE.equals(create);
    }

    private static List<TicketingSite> toTicketingSites(List<KopisRelate> relates) {
        if (relates == null) {
            return new ArrayList<>();
        }
        return relates.stream()
                .map(relate -> TicketingSite.builder()
                        .name(blankToNull(relate.getName()))
                        .url(blankToNull(relate.getUrl()))
                        .build())
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static Boolean yn(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            return null;
        }
        return "Y".equalsIgnoreCase(trimmed);
    }

    private static LocalDate parseDate(String value) {
        String trimmed = blankToNull(value);
        return trimmed != null ? LocalDate.parse(trimmed, KOPIS_DATE) : null;
    }

    private static LocalDateTime parseDateTime(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            return null;
        }
        // 일부 응답은 "yyyy-MM-dd HH:mm:ss.SSSSSS"처럼 초 단위 뒤에 마이크로초가 붙어 온다.
        if (trimmed.length() > 19) {
            trimmed = trimmed.substring(0, 19);
        }
        return LocalDateTime.parse(trimmed, KOPIS_DATE_TIME);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
