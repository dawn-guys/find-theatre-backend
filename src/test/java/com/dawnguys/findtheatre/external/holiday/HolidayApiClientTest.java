package com.dawnguys.findtheatre.external.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dawnguys.findtheatre.external.holiday.dto.HolidayApiItem;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HolidayApiClientTest {

    private static final String BASE_URL = "http://holiday.test/SpcdeInfoService";
    private static final String HOLIDAYS_RESPONSE = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<response><header><resultCode>00</resultCode><resultMsg>NORMAL SERVICE.</resultMsg></header>"
            + "<body><items>"
            + "<item><dateKind>01</dateKind><dateName>개천절</dateName><isHoliday>Y</isHoliday><locdate>20261003</locdate><seq>1</seq></item>"
            + "<item><dateKind>01</dateKind><dateName>대체공휴일</dateName><isHoliday>Y</isHoliday><locdate>20261005</locdate><seq>1</seq></item>"
            + "</items><numOfRows>100</numOfRows><pageNo>1</pageNo><totalCount>2</totalCount></body></response>";
    private static final String SINGLE_RESPONSE = "<response><header><resultCode>00</resultCode><resultMsg>NORMAL SERVICE.</resultMsg></header>"
            + "<body><items><item><dateName>신정</dateName><isHoliday>Y</isHoliday><locdate>20990101</locdate></item></items>"
            + "<totalCount>1</totalCount></body></response>";
    private static final String EMPTY_RESPONSE = "<response><header><resultCode>00</resultCode><resultMsg>NORMAL SERVICE.</resultMsg></header>"
            + "<body><items/><numOfRows>100</numOfRows><pageNo>1</pageNo><totalCount>0</totalCount></body></response>";
    // 공공데이터포털 게이트웨이 오류는 HTTP 200에 다른 루트 요소로 온다.
    private static final String KEY_ERROR_RESPONSE = "<OpenAPI_ServiceResponse><cmmMsgHeader>"
            + "<errMsg>SERVICE ERROR</errMsg><returnAuthMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</returnAuthMsg>"
            + "<returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>";

    private MockRestServiceServer server;
    private HolidayApiClient holidayApiClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        holidayApiClient = new HolidayApiClient(builder.build(), new HolidayApiProperties(BASE_URL, "test-key"));
    }

    @Test
    void 연도로_한_해_공휴일을_조회한다() {
        // given
        server.expect(requestTo(startsWith(BASE_URL + "/getRestDeInfo?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("serviceKey", "test-key"))
                .andExpect(queryParam("solYear", "2026"))
                .andExpect(queryParam("numOfRows", "100"))
                .andRespond(withSuccess(HOLIDAYS_RESPONSE, MediaType.APPLICATION_XML));

        // when
        List<HolidayApiItem> items = holidayApiClient.fetchHolidays(2026);

        // then
        server.verify();
        assertThat(items).extracting(HolidayApiItem::getLocdate).containsExactly("20261003", "20261005");
        assertThat(items).extracting(HolidayApiItem::getDateName).containsExactly("개천절", "대체공휴일");
        assertThat(items).allMatch(HolidayApiItem::isHolidayYes);
    }

    @Test
    void 인증키의_특수문자는_인코딩해서_보낸다() {
        // given: Encoding 키(%2B 등)를 넣어도 한 번만 인코딩되고, '+'가 그대로 나가 공백으로 읽히지 않아야 한다.
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer keyServer = MockRestServiceServer.bindTo(builder).build();
        HolidayApiClient client = new HolidayApiClient(builder.build(),
                new HolidayApiProperties(BASE_URL, "ab%2Bc%2Fd%3D%3D"));
        keyServer.expect(request -> assertThat(request.getURI().getRawQuery())
                        .contains("serviceKey=ab%2Bc%2Fd%3D%3D"))
                .andRespond(withSuccess(EMPTY_RESPONSE, MediaType.APPLICATION_XML));

        // when
        client.fetchHolidays(2026);

        // then
        keyServer.verify();
    }

    @Test
    void 공휴일이_한_건이어도_목록으로_읽는다() {
        server.expect(requestTo(startsWith(BASE_URL + "/getRestDeInfo?")))
                .andRespond(withSuccess(SINGLE_RESPONSE, MediaType.APPLICATION_XML));

        assertThat(holidayApiClient.fetchHolidays(2099)).extracting(HolidayApiItem::getDateName).containsExactly("신정");
    }

    @Test
    void 공휴일이_없으면_빈_목록이다() {
        server.expect(requestTo(startsWith(BASE_URL + "/getRestDeInfo?")))
                .andRespond(withSuccess(EMPTY_RESPONSE, MediaType.APPLICATION_XML));

        assertThat(holidayApiClient.fetchHolidays(2100)).isEmpty();
    }

    @Test
    void 인증키_오류처럼_정상_헤더가_없으면_예외다() {
        server.expect(requestTo(startsWith(BASE_URL + "/getRestDeInfo?")))
                .andRespond(withSuccess(KEY_ERROR_RESPONSE, MediaType.APPLICATION_XML));

        assertThatThrownBy(() -> holidayApiClient.fetchHolidays(2026))
                .isInstanceOf(HolidayApiException.class)
                .hasMessageContaining("year=2026");
    }
}
