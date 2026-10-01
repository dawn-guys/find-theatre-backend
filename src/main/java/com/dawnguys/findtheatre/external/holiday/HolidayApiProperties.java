package com.dawnguys.findtheatre.external.holiday;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.web.util.UriUtils;

/**
 * 공공데이터포털 한국천문연구원 특일 정보 API.
 *
 * @param serviceKey 공공데이터포털 일반 인증키. Encoding 키와 Decoding 키 중 어느 것을 넣어도 된다.
 */
@ConfigurationProperties(prefix = "holiday-api")
public record HolidayApiProperties(String baseUrl, String serviceKey) {

    /**
     * 요청할 때 쿼리 값을 직접 인코딩하므로, Encoding 키(%2B 등)는 먼저 풀어야 두 번 인코딩되지 않는다.
     * UriUtils.decode는 %XX만 풀고 '+'는 공백으로 바꾸지 않아 Decoding 키를 넣어도 그대로다.
     */
    public String decodedServiceKey() {
        return serviceKey == null ? null : UriUtils.decode(serviceKey, StandardCharsets.UTF_8);
    }
}
