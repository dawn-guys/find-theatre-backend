package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.external.holiday.HolidayApiProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@RequiredArgsConstructor
public class HolidayClientConfig {

    // 사용자는 HolidayService가 정한 시간까지만 기다리고 호출은 뒤에서 이어지므로 넉넉하게 둔다. 메모리가 모자란 서버가
    // 필요한 클래스를 디스크에서 읽는 동안에는 TLS 연결에만 몇 초가 걸려, 짧게 두면 API가 정상이어도 실패한다.
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    /** 연결 시간까지 포함한 요청 전체의 제한 시간. */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

    private final HolidayApiProperties holidayApiProperties;

    @Bean
    public RestClient holidayRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);

        return RestClient.builder()
                .baseUrl(holidayApiProperties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
