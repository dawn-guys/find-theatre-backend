package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class KopisFacilityDetailItem extends KopisResultItem {

    @JacksonXmlProperty(localName = "mt10id")
    private String mt10id;

    @JacksonXmlProperty(localName = "fcltynm")
    private String facilityName;

    @JacksonXmlProperty(localName = "adres")
    private String address;

    @JacksonXmlProperty(localName = "la")
    private String latitude;

    @JacksonXmlProperty(localName = "lo")
    private String longitude;

    @JacksonXmlProperty(localName = "telno")
    private String telno;

    @JacksonXmlProperty(localName = "relateurl")
    private String websiteUrl;
}
