package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

@JacksonXmlRootElement(localName = "dbs")
public class KopisPerformanceDetailResponse {

    @JacksonXmlProperty(localName = "db")
    private KopisPerformanceDetailItem performance;

    public KopisPerformanceDetailItem getPerformance() {
        return performance;
    }
}
