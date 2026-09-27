package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class KopisPerformanceItem extends KopisResultItem {

    @JacksonXmlProperty(localName = "mt20id")
    private String mt20id;

    @JacksonXmlProperty(localName = "prfnm")
    private String title;

    @JacksonXmlProperty(localName = "prfpdfrom")
    private String startDate;

    @JacksonXmlProperty(localName = "prfpdto")
    private String endDate;

    @JacksonXmlProperty(localName = "fcltynm")
    private String facilityName;

    @JacksonXmlProperty(localName = "poster")
    private String posterUrl;

    @JacksonXmlProperty(localName = "area")
    private String area;

    @JacksonXmlProperty(localName = "genrenm")
    private String genreName;

    @JacksonXmlProperty(localName = "openrun")
    private String openRun;

    @JacksonXmlProperty(localName = "prfstate")
    private String state;
}
