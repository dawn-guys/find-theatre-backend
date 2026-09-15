package com.dawnguys.findtheatre.external.kopis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;

@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
public class KopisRelate {

    @JacksonXmlProperty(localName = "relatenm")
    private String name;

    @JacksonXmlProperty(localName = "relateurl")
    private String url;
}
