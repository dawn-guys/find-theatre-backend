package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityListResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceListResponse;
import com.dawnguys.findtheatre.external.kopis.dto.KopisResultItem;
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

        return checkList(response != null ? response.getPerformances() : List.of(), "공연목록");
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

        return checkItem(response != null ? response.getPerformance() : null, "공연상세 " + mt20id);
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

        return checkItem(response != null ? response.getFacility() : null, "공연시설상세 " + mt10id);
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

        return checkList(response != null ? response.getFacilities() : List.of(), "공연시설목록");
    }

    /**
     * KOPIS는 오류도 HTTP 200에 결과 코드 항목 하나로 돌려준다. 확인하지 않으면 "ID가 빈 항목 1건"으로 읽힌다.
     * 데이터 없음(04)은 빈 목록으로, 그 밖의 오류는 KopisApiErrorException으로 바꾼다.
     */
    private static <T extends KopisResultItem> List<T> checkList(List<T> items, String api) {
        for (T item : items) {
            if (item.isNoData()) {
                return List.of();
            }
            if (item.isError()) {
                throw new KopisApiErrorException(api, item.getReturnCode(), item.getErrorMessage());
            }
        }
        return items;
    }

    /** 데이터 없음(04)은 null로, 그 밖의 오류는 KopisApiErrorException으로 바꾼다. */
    private static <T extends KopisResultItem> T checkItem(T item, String api) {
        if (item == null || item.isNoData()) {
            return null;
        }
        if (item.isError()) {
            throw new KopisApiErrorException(api, item.getReturnCode(), item.getErrorMessage());
        }
        return item;
    }
}
