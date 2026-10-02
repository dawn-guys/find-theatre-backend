package com.dawnguys.findtheatre.external.holiday.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class HolidayApiItem {

    /** yyyyMMdd */
    private String locdate;

    private String dateName;

    /** 공공기관 휴일 여부(Y/N). getRestDeInfo는 공휴일만 돌려주지만 그래도 Y만 쓴다. */
    private String isHoliday;

    public boolean isHolidayYes() {
        return "Y".equals(isHoliday);
    }
}
