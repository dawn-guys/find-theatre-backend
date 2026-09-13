package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

import java.util.List;

@JacksonXmlRootElement(localName = "dbs")
public class KopisPerformanceListResponse {

    @JacksonXmlProperty(localName = "db")
    @JacksonXmlElementWrapper(useWrapping = false)
    private List<KopisPerformanceItem> performances;

    public List<KopisPerformanceItem> getPerformances() {
        return performances != null ? performances : List.of();
    }
}
