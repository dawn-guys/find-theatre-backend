package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceListResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
@RequiredArgsConstructor
public class KopisClient {

    private static final DateTimeFormatter KOPIS_DATE = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    private final RestClient kopisRestClient;
    private final KopisProperties kopisProperties;

    /**
     * 공연목록을 조회합니다.
     * KOPIS 제약: stdate~eddate 범위는 최대 31일, rows는 최대 100건.
     */
    public List<KopisPerformanceItem> fetchPerformances(
            LocalDate startDate, LocalDate endDate, int page, int rows
    ) {
        KopisPerformanceListResponse response = kopisRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/pblprfr")
                        .queryParam("service", kopisProperties.apiKey())
                        .queryParam("stdate", startDate.format(KOPIS_DATE))
                        .queryParam("eddate", endDate.format(KOPIS_DATE))
                        .queryParam("cpage", page)
                        .queryParam("rows", rows)
                        .build())
                .retrieve()
                .body(KopisPerformanceListResponse.class);

        return response != null ? response.getPerformances() : List.of();
    }
}
