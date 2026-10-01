package com.dawnguys.findtheatre.external.holiday.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import java.util.List;
import lombok.Getter;

/**
 * 특일 정보 API(getRestDeInfo) 응답.
 * {@code <response><header><resultCode>00</resultCode>...</header><body><items><item>...</item></items></body></response>}
 */
@Getter
@JsonIgnoreProperties(ignoreUnknown = true)
@JacksonXmlRootElement(localName = "response")
public class HolidayApiResponse {

    private Header header;
    private Body body;

    public boolean isSuccess() {
        return header != null && "00".equals(header.getResultCode());
    }

    public List<HolidayApiItem> getItems() {
        return body != null && body.getItems() != null ? body.getItems() : List.of();
    }

    @Getter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Header {

        private String resultCode;
        private String resultMsg;
    }

    @Getter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Body {

        @JacksonXmlElementWrapper(localName = "items")
        @JacksonXmlProperty(localName = "item")
        private List<HolidayApiItem> items;
    }
}
