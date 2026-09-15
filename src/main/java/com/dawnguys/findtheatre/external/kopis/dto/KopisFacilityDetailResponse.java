package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

@JacksonXmlRootElement(localName = "dbs")
public class KopisFacilityDetailResponse {

    @JacksonXmlProperty(localName = "db")
    private KopisFacilityDetailItem facility;

    public KopisFacilityDetailItem getFacility() {
        return facility;
    }
}
