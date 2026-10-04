package com.dawnguys.findtheatre.auth.oauth;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2LoginFailureHandler extends SimpleUrlAuthenticationFailureHandler {

    private final OAuth2ErrorService oAuth2ErrorService;

    @Value("${app.oauth2.redirect-uri}")
    private String redirectUri;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException, ServletException {
        // 성공 핸들러와 대칭으로, 실패 시에도 세션을 정리한다(세션 고정 방지).
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }

        String errorType = "social_login_failed";
        String detail = null;

        if (exception instanceof OAuth2AuthenticationException oauth2Exception) {
            log.warn("OAuth2 로그인 실패: errorCode={}, description={}",
                    oauth2Exception.getError().getErrorCode(),
                    oauth2Exception.getError().getDescription(), exception);

            if ("duplicate_email".equals(oauth2Exception.getError().getErrorCode())) {
                errorType = "duplicate_email";
                detail = oauth2Exception.getError().getDescription();
            }
        } else {
            log.warn("OAuth2 로그인 실패: {}", exception.getMessage(), exception);
        }

        // 보안: provider 같은 세부정보를 URL에 직접 노출하지 않고, 서버에만 저장한 뒤
        // 짧은 TTL의 1회용 opaque 코드로만 전달한다.
        String errorCode = oAuth2ErrorService.issue(errorType, detail);

        String targetUrl = UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam("error_code", errorCode)
                .build().toUriString();

        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }
}