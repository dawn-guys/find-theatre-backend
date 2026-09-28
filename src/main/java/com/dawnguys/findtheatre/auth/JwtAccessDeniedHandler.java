package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.common.exception.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 인증은 됐지만 권한이 없을 때(403). 이것도 필터 단계라 @RestControllerAdvice를 타지 않으므로
 * JwtAuthenticationEntryPoint와 같은 방식으로 RFC 9457 본문을 직접 쓴다. 등록하지 않으면
 * Spring Security 기본 처리가 빈 본문이나 서블릿 기본 에러 페이지를 내보낸다.
 */
@Component
@RequiredArgsConstructor
public class JwtAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        ErrorCode errorCode = ErrorCode.FORBIDDEN;
        ProblemDetail problemDetail = ProblemDetailFactory.create(
                errorCode.getStatus(), errorCode.getCode(), errorCode.getTitle(),
                errorCode.getMessage(), request);

        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(problemDetail));
    }
}
