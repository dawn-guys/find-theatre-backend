package com.dawnguys.findtheatre.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

// GlobalExceptionHandler와 JwtAuthenticationEntryPoint가 동일한 RFC 9457 형식으로
// 응답을 만들 수 있도록 공통 로직을 이 곳으로 뽑아냈다. GlobalExceptionHandler는
// @RestControllerAdvice 안에서만 동작해 인증 실패(401, 필터 단계에서 발생)는 잡지
// 못하므로, 같은 포맷이 필요한 곳에서는 이 클래스를 직접 호출한다.
public final class ProblemDetailFactory {

    private static final String ERROR_TYPE_BASE_URI = "https://showmoa.app/errors/";

    private ProblemDetailFactory() {
    }

    public static ProblemDetail create(HttpStatus status, String code, String title, String detail,
            HttpServletRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setType(URI.create(ERROR_TYPE_BASE_URI + code));
        problemDetail.setTitle(title);
        problemDetail.setInstance(URI.create(request.getRequestURI()));
        return problemDetail;
    }
}