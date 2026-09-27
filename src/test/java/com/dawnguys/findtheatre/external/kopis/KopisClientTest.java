package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    // 2026-09-27 실제 KOPIS 응답(HTTP 200)
    private static final String KEY_ERROR_RESPONSE = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<dbs><db><returncode>02</returncode><errmsg>SERVICE KEY IS NOT REGISTERED ERROR</errmsg>"
            + "<responsetime>2026-09-27 00:15:16</responsetime></db></dbs>";
    private static final String NO_DATA_RESPONSE = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<dbs><db><returncode>04</returncode><errmsg>NODATA ERROR</errmsg>"
            + "<responsetime>2026-09-27 00:35:38</responsetime></db></dbs>";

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

    @Test
    void 키_오류_응답이면_목록_상세_공연시설_조회_모두_KOPIS_오류_예외가_난다() {
        // given
        respondToAll(KEY_ERROR_RESPONSE);

        // when & then
        assertThatThrownBy(() -> kopisClient.fetchPerformances(
                LocalDate.of(2026, 9, 27), LocalDate.of(2026, 9, 30), 1, 100, null))
                .isInstanceOf(KopisApiErrorException.class)
                .hasMessageContaining("공연목록")
                .hasMessageContaining("returncode=02")
                .hasMessageContaining("SERVICE KEY IS NOT REGISTERED ERROR");
        assertThatThrownBy(() -> kopisClient.fetchPerformanceDetail("PF1"))
                .isInstanceOf(KopisApiErrorException.class).hasMessageContaining("공연상세 PF1");
        assertThatThrownBy(() -> kopisClient.fetchFacilityDetail("FC1"))
                .isInstanceOf(KopisApiErrorException.class).hasMessageContaining("공연시설상세 FC1");
        assertThatThrownBy(() -> kopisClient.searchFacilitiesByName("극장"))
                .isInstanceOf(KopisApiErrorException.class).hasMessageContaining("공연시설목록");
        server.verify();
    }

    @Test
    void 데이터_없음_응답이면_상세는_null이고_목록은_비어_있다() {
        // given
        respondToAll(NO_DATA_RESPONSE);

        // when & then
        assertThat(kopisClient.fetchPerformances(LocalDate.of(2026, 9, 27), LocalDate.of(2026, 9, 30), 1, 100, null))
                .isEmpty();
        assertThat(kopisClient.fetchPerformanceDetail("PF999999999")).isNull();
        assertThat(kopisClient.fetchFacilityDetail("FC999999")).isNull();
        assertThat(kopisClient.searchFacilitiesByName("없는 극장")).isEmpty();
        server.verify();
    }

    /** 목록·상세·공연시설상세·공연시설목록 순서로 같은 본문을 응답한다. */
    private void respondToAll(String body) {
        for (String path : List.of("/pblprfr?", "/pblprfr/", "/prfplc/", "/prfplc?")) {
            server.expect(requestTo(startsWith(BASE_URL + path)))
                    .andRespond(withSuccess(body, MediaType.APPLICATION_XML));
        }
    }
}
