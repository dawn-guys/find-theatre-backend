package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;

/**
 * 공연시설목록(prfplc) API 응답 항목. sido/gugun은 이 목록 API에만 있고
 * 공연시설상세 API에는 없어서, 시설명으로 목록을 검색해 얻어온다.
 */
@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class KopisFacilityItem extends KopisResultItem {

    @JacksonXmlProperty(localName = "mt10id")
    private String mt10id;

    @JacksonXmlProperty(localName = "fcltynm")
    private String facilityName;

    @JacksonXmlProperty(localName = "sidonm")
    private String sido;

    @JacksonXmlProperty(localName = "gugunnm")
    private String gugun;
}
