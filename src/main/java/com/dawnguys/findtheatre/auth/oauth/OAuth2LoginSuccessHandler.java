package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.user.User;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
@RequiredArgsConstructor
public class OAuth2LoginSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final AuthService authService;
    private final OAuth2ErrorService oAuth2ErrorService;

    @Value("${app.oauth2.redirect-uri}")
    private String redirectUri;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        CustomOAuth2User oAuth2User = (CustomOAuth2User) authentication.getPrincipal();
        User user = oAuth2User.getUser();

        // 세션을 지우기 전에 로그인 시작 때 저장해 둔 challenge를 먼저 읽는다.
        HttpSession session = request.getSession(false);
        String codeChallenge = session == null ? null
                : (String) session.getAttribute(PkceAuthorizationRequestResolver.CODE_CHALLENGE_SESSION_KEY);

        SecurityContextHolder.clearContext();
        if (session != null) {
            session.invalidate();
        }

        String targetUrl;
        if (codeChallenge == null) {
            // challenge 없이는 code를 안전하게 묶을 수 없다(구버전 프론트 등). 토큰 없이 실패로 돌려보낸다.
            targetUrl = UriComponentsBuilder.fromUriString(redirectUri)
                    .queryParam("error_code", oAuth2ErrorService.issue("social_login_failed", null))
                    .build().toUriString();
        } else {
            String code = authService.issueOAuthCode(user.getId(), codeChallenge);
            targetUrl = UriComponentsBuilder.fromUriString(redirectUri)
                    .queryParam("code", code)
                    .build().toUriString();
        }

        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }
}