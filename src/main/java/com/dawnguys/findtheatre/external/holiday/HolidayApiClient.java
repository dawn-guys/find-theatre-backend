package com.dawnguys.findtheatre.external.holiday;

import com.dawnguys.findtheatre.external.holiday.dto.HolidayApiItem;
import com.dawnguys.findtheatre.external.holiday.dto.HolidayApiResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@RequiredArgsConstructor
public class HolidayApiClient {

    // 한 해 공휴일은 20건 안팎이라 한 페이지로 충분하다.
    private static final int ROWS = 100;

    private final RestClient holidayRestClient;
    private final HolidayApiProperties holidayApiProperties;

    /**
     * 그 해의 공휴일(대체공휴일·임시공휴일 포함)을 조회합니다. solMonth를 빼면 한 해 전체를 돌려줍니다.
     */
    public List<HolidayApiItem> fetchHolidays(int year) {
        HolidayApiResponse response = holidayRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/getRestDeInfo")
                        // 인증키의 +, /, = 가 인코딩되도록 URI 변수로 넘긴다. queryParam에 값을 바로 넣으면
                        // 템플릿 일부로 취급돼 '+'가 그대로 나가고 서버에서 공백으로 읽힌다.
                        .queryParam("serviceKey", "{serviceKey}")
                        .queryParam("solYear", year)
                        .queryParam("numOfRows", ROWS)
                        .build(holidayApiProperties.decodedServiceKey()))
                .retrieve()
                .body(HolidayApiResponse.class);

        if (response == null || !response.isSuccess()) {
            String result = response != null && response.getHeader() != null
                    ? response.getHeader().getResultCode() + " " + response.getHeader().getResultMsg()
                    : "응답 헤더 없음(인증키 오류 등)";
            throw new HolidayApiException("특일 정보 API 오류 응답 - year=" + year + ", " + result);
        }
        return response.getItems();
    }
}
