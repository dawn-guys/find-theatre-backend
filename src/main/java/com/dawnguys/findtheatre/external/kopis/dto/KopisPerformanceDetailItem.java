package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import java.util.List;
import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class KopisPerformanceDetailItem extends KopisResultItem {

    @JacksonXmlProperty(localName = "mt20id")
    private String mt20id;

    @JacksonXmlProperty(localName = "mt10id")
    private String mt10id;

    @JacksonXmlProperty(localName = "prfnm")
    private String title;

    @JacksonXmlProperty(localName = "frstregdt")
    private String registeredAt;

    @JacksonXmlProperty(localName = "prfpdfrom")
    private String startDate;

    @JacksonXmlProperty(localName = "prfpdto")
    private String endDate;

    @JacksonXmlProperty(localName = "fcltynm")
    private String facilityName;

    @JacksonXmlProperty(localName = "prfcast")
    private String cast;

    @JacksonXmlProperty(localName = "prfruntime")
    private String runtime;

    @JacksonXmlProperty(localName = "prfage")
    private String ageLimit;

    @JacksonXmlProperty(localName = "pcseguidance")
    private String ticketPrice;

    @JacksonXmlProperty(localName = "poster")
    private String posterUrl;

    @JacksonXmlProperty(localName = "sty")
    private String synopsis;

    @JacksonXmlProperty(localName = "area")
    private String area;

    @JacksonXmlProperty(localName = "genrenm")
    private String genre;

    @JacksonXmlProperty(localName = "openrun")
    private String openRun;

    @JacksonXmlProperty(localName = "visit")
    private String visit;

    @JacksonXmlProperty(localName = "child")
    private String forChildren;

    @JacksonXmlProperty(localName = "daehakro")
    private String daehakro;

    @JacksonXmlProperty(localName = "festival")
    private String festival;

    @JacksonXmlProperty(localName = "musicallicense")
    private String musicalLicense;

    @JacksonXmlProperty(localName = "musicalcreate")
    private String musicalCreate;

    @JacksonXmlProperty(localName = "updatedate")
    private String updatedAt;

    @JacksonXmlProperty(localName = "prfstate")
    private String state;

    @JacksonXmlProperty(localName = "dtguidance")
    private String showTimeGuidance;

    @JacksonXmlElementWrapper(localName = "styurls")
    @JacksonXmlProperty(localName = "styurl")
    private List<String> introImageUrls;

    @JacksonXmlElementWrapper(localName = "relates")
    @JacksonXmlProperty(localName = "relate")
    private List<KopisRelate> relates;
}
