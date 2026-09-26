package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

class KopisClientTest {

    private static final String BASE_URL = "http://kopis.test/openApi/restful";
    private static final String LIST_RESPONSE =
            "<dbs><db><mt20id>PF000001</mt20id><prfnm>테스트 공연</prfnm></db></dbs>";

    private MockRestServiceServer server;
    private KopisClient kopisClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        kopisClient = new KopisClient(builder.build(), new KopisProperties(BASE_URL, "test-key"));
    }

    @Test
    void afterDate를_넘기면_afterdate_파라미터가_붙는다() {
        // given
        server.expect(requestTo(startsWith(BASE_URL + "/pblprfr?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("service", "test-key"))
                .andExpect(queryParam("stdate", "20260801"))
                .andExpect(queryParam("eddate", "20260831"))
                .andExpect(queryParam("cpage", "2"))
                .andExpect(queryParam("rows", "100"))
                .andExpect(queryParam("afterdate", "20260920"))
                .andRespond(withSuccess(LIST_RESPONSE, MediaType.APPLICATION_XML));

        // when
        List<KopisPerformanceItem> items = kopisClient.fetchPerformances(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), 2, 100, LocalDate.of(2026, 9, 20));

        // then
        server.verify();
        assertThat(items).extracting(KopisPerformanceItem::getMt20id).containsExactly("PF000001");
    }

    @Test
    void afterDate가_null이면_afterdate_파라미터가_없다() {
        // given
        server.expect(requestTo(startsWith(BASE_URL + "/pblprfr?")))
                .andExpect(queryParam("service", "test-key"))
                .andExpect(queryParam("stdate", "20260801"))
                .andExpect(queryParam("eddate", "20260831"))
                .andExpect(queryParam("cpage", "1"))
                .andExpect(queryParam("rows", "100"))
                .andExpect(request -> assertThat(
                        UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams())
                        .doesNotContainKey("afterdate"))
                .andRespond(withSuccess(LIST_RESPONSE, MediaType.APPLICATION_XML));

        // when
        List<KopisPerformanceItem> items = kopisClient.fetchPerformances(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), 1, 100, null);

        // then
        server.verify();
        assertThat(items).hasSize(1);
    }
}
