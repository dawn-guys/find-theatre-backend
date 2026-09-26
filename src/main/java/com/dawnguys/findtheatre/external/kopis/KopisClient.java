package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityListResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceListResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class KopisClient {

    private static final DateTimeFormatter KOPIS_DATE = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    private final RestClient kopisRestClient;
    private final KopisProperties kopisProperties;

    /**
     * 공연목록을 조회합니다.
     * KOPIS 제약: stdate~eddate 범위는 최대 31일, rows는 최대 100건.
     *
     * @param afterDate null이 아니면 이 날짜 이후 등록·수정된 공연만 조회합니다(KOPIS afterdate).
     */
    public List<KopisPerformanceItem> fetchPerformances(
            LocalDate startDate, LocalDate endDate, int page, int rows, LocalDate afterDate
    ) {
        KopisPerformanceListResponse response = kopisRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/pblprfr")
                        .queryParam("service", kopisProperties.apiKey())
                        .queryParam("stdate", startDate.format(KOPIS_DATE))
                        .queryParam("eddate", endDate.format(KOPIS_DATE))
                        .queryParam("cpage", page)
                        .queryParam("rows", rows)
                        .queryParamIfPresent("afterdate",
                                Optional.ofNullable(afterDate).map(date -> date.format(KOPIS_DATE)))
                        .build())
                .retrieve()
                .body(KopisPerformanceListResponse.class);

        return response != null ? response.getPerformances() : List.of();
    }

    /**
     * 공연상세를 조회합니다.
     */
    public KopisPerformanceDetailItem fetchPerformanceDetail(String mt20id) {
        KopisPerformanceDetailResponse response = kopisRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/pblprfr/{mt20id}")
                        .queryParam("service", kopisProperties.apiKey())
                        .build(mt20id))
                .retrieve()
                .body(KopisPerformanceDetailResponse.class);

        return response != null ? response.getPerformance() : null;
    }

    /**
     * 공연시설상세를 조회합니다. sido/gugun은 이 응답에 없어 searchFacilitiesByName으로 별도 조회해야 합니다.
     */
    public KopisFacilityDetailItem fetchFacilityDetail(String mt10id) {
        KopisFacilityDetailResponse response = kopisRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/prfplc/{mt10id}")
                        .queryParam("service", kopisProperties.apiKey())
                        .build(mt10id))
                .retrieve()
                .body(KopisFacilityDetailResponse.class);

        return response != null ? response.getFacility() : null;
    }

    /**
     * 공연시설명으로 공연시설목록을 검색합니다(sido/gugun 조회용). 부분일치 검색이라 여러 건이 올 수 있습니다.
     */
    public List<KopisFacilityItem> searchFacilitiesByName(String facilityName) {
        KopisFacilityListResponse response = kopisRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/prfplc")
                        .queryParam("service", kopisProperties.apiKey())
                        .queryParam("cpage", 1)
                        .queryParam("rows", 10)
                        .queryParam("shprfnmfct", facilityName)
                        .build())
                .retrieve()
                .body(KopisFacilityListResponse.class);

        return response != null ? response.getFacilities() : List.of();
    }
}
