package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

import java.util.List;

@JacksonXmlRootElement(localName = "dbs")
public class KopisFacilityListResponse {

    @JacksonXmlProperty(localName = "db")
    @JacksonXmlElementWrapper(useWrapping = false)
    private List<KopisFacilityItem> facilities;

    public List<KopisFacilityItem> getFacilities() {
        return facilities != null ? facilities : List.of();
    }
}
