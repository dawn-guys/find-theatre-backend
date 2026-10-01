package com.dawnguys.findtheatre.auth.oauth;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Component
public class OAuth2LoginFailureHandler extends SimpleUrlAuthenticationFailureHandler {

        @Value("${app.oauth2.redirect-uri}")
        private String redirectUri;

        @Override
        public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                        AuthenticationException exception) throws IOException, ServletException {

                String errorCode = "social_login_failed";

                if (exception instanceof OAuth2AuthenticationException oauth2Exception) {
                        log.warn("OAuth2 로그인 실패: errorCode={}, description={}",
                                        oauth2Exception.getError().getErrorCode(),
                                        oauth2Exception.getError().getDescription(), exception);
                } else {
                        log.warn("OAuth2 로그인 실패: {}", exception.getMessage(), exception);
                }

                String targetUrl = UriComponentsBuilder.fromUriString(redirectUri)
                                .queryParam("error", errorCode)
                                .build().toUriString();

                getRedirectStrategy().sendRedirect(request, response, targetUrl);
        }
}