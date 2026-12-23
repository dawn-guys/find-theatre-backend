package com.dawnguys.findtheatre.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.dawnguys.findtheatre.external.map.NaverApiHubProperties;
import com.dawnguys.findtheatre.external.map.NaverMapProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

class NaverMapClientConfigTest {

    @Test
    void 두_지도_클라이언트는_JDK_요청_팩터리를_사용한다() {
        NaverMapClientConfig config = new NaverMapClientConfig(
                new NaverMapProperties("https://example.com", "test-id", "test-key"),
                new NaverApiHubProperties("https://example.org", "test-id", "test-key"));

        assertThat(ReflectionTestUtils.getField(config.naverMapRestClient(), "clientRequestFactory"))
                .isInstanceOf(JdkClientHttpRequestFactory.class);
        assertThat(ReflectionTestUtils.getField(config.naverApiHubRestClient(), "clientRequestFactory"))
                .isInstanceOf(JdkClientHttpRequestFactory.class);
    }
}
