package com.dawnguys.findtheatre.external.holiday;

/**
 * 특일 정보 API가 정상 결과(resultCode 00)를 돌려주지 않았다. 공공데이터포털은 인증키 오류 같은 게이트웨이 오류를
 * HTTP 200에 다른 형식(OpenAPI_ServiceResponse)으로 돌려주므로, 응답 헤더가 없는 것도 오류로 본다.
 */
public class HolidayApiException extends RuntimeException {

    public HolidayApiException(String message) {
        super(message);
    }
}
