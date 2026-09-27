package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;

/**
 * KOPIS 응답 항목(<db>)의 결과 코드. KOPIS는 오류일 때도 HTTP 200에 이 항목 하나만 담아 돌려주고
 * (예: 02 SERVICE KEY IS NOT REGISTERED ERROR, 04 NODATA ERROR), 정상 응답에는 returncode가 없다.
 */
@Getter
public abstract class KopisResultItem {

    private static final String SUCCESS = "00";
    private static final String NO_DATA = "04";

    @JacksonXmlProperty(localName = "returncode")
    private String returnCode;

    @JacksonXmlProperty(localName = "errmsg")
    private String errorMessage;

    /** 요청한 데이터가 없다(없는 공연 ID의 상세 등). 오류가 아니라 "없음"으로 다룬다. */
    @JsonIgnore
    public boolean isNoData() {
        return NO_DATA.equals(returnCode);
    }

    /** 데이터 없음(04)을 뺀 오류 결과 코드다. */
    @JsonIgnore
    public boolean isError() {
        return returnCode != null && !SUCCESS.equals(returnCode) && !isNoData();
    }
}
