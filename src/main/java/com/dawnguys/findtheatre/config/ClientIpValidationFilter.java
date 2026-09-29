package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.common.exception.ProblemDetailFactory;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import tools.jackson.databind.ObjectMapper;

/**
 * server.tomcat.remoteip(RemoteIpValve)가 X-Forwarded-For를 반영해 getRemoteAddr()를
 * 재계산해준 "다음"에 실행되어, 그 값이 실제로 유효한 IP 형식인지 검증한다.
 *
 * RemoteIpValve는 신뢰하는 프록시 대역에서 온 요청이면 헤더 값을 그대로 getRemoteAddr()에
 * 반영하지만, 그 값이 IP처럼 생겼는지는 검증하지 않는다. 그래서 "198.51.100.1, "처럼
 * 끝에 빈 값이 붙은 헤더가 오면 getRemoteAddr()가 빈 문자열이 되어버리는 문제가 있다.
 * 이 필터는 그 값을 검증해서, IP 형식이 아니면 요청을 그 자리에서 400으로 막는다.
 * (신뢰하지 않는 대역에서 온 요청은 RemoteIpValve가 애초에 헤더를 반영하지 않으므로
 * 여기서는 항상 실제 소켓 접속 IP가 들어오고, 이 검증에 걸릴 일이 없다.)
 */
@RequiredArgsConstructor
public class ClientIpValidationFilter implements Filter {

    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3}\\.){3}\\d{1,3}$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:]+$");

    private final ObjectMapper objectMapper;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String remoteAddr = request.getRemoteAddr();
        if (!isValidIp(remoteAddr)) {
            // sendError는 /error로 포워딩되어 Spring Boot 기본 에러 JSON(timestamp/error/path)이
            // 나간다. 다른 에러와 형식을 맞추기 위해 RFC 9457 본문을 직접 쓴다.
            writeProblemDetail((HttpServletRequest) request, (HttpServletResponse) response);
            return;
        }
        chain.doFilter(request, response);
    }

    private void writeProblemDetail(HttpServletRequest request, HttpServletResponse response) throws IOException {
        ProblemDetail problemDetail = ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST, "invalid-client-ip", "Invalid Client Ip",
                "요청의 클라이언트 IP를 확인할 수 없습니다.", request);

        response.setStatus(HttpStatus.BAD_REQUEST.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(problemDetail));
    }

    private boolean isValidIp(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        return IPV4.matcher(value).matches() || IPV6.matcher(value).matches();
    }
}
