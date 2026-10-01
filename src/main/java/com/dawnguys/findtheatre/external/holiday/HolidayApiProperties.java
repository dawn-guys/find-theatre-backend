package com.dawnguys.findtheatre.external.holiday;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 공공데이터포털 한국천문연구원 특일 정보 API.
 *
 * @param serviceKey 공공데이터포털 일반 인증키 중 Decoding 키. 요청할 때 직접 인코딩하므로 Encoding 키를 넣으면 두 번 인코딩된다.
 */
@ConfigurationProperties(prefix = "holiday-api")
public record HolidayApiProperties(String baseUrl, String serviceKey) {
}
