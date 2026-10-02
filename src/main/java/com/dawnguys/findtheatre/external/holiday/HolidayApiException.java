package com.dawnguys.findtheatre.external.holiday;

/**
 * 특일 정보 API가 정상 결과(resultCode 00)를 돌려주지 않았다. 공공데이터포털 게이트웨이 오류(인증키 오류 등)는
 * 다른 형식(OpenAPI_ServiceResponse)으로 오고 HTTP 200일 때도 있으므로, 응답 헤더가 없는 것도 오류로 본다.
 */
public class HolidayApiException extends RuntimeException {

    public HolidayApiException(String message) {
        super(message);
    }
}
