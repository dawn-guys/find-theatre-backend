package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.user.User;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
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

    public static final String OAUTH_CODE_VERIFIER_COOKIE = "oauth_code_verifier";
    private static final int VERIFIER_COOKIE_MAX_AGE_SECONDS = 60; // AuthService의 OAUTH_CODE_EXPIRATION과 동일하게 유지

    private final AuthService authService;

    @Value("${app.oauth2.redirect-uri}")
    private String redirectUri;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        CustomOAuth2User oAuth2User = (CustomOAuth2User) authentication.getPrincipal();
        User user = oAuth2User.getUser();

        AuthService.OAuthCodeIssueResult issued = authService.issueOAuthCode(user.getId());

        // 보안: verifier는 HttpOnly 쿠키로만 전달한다 (JS로 읽을 수 없고, URL에도 노출 안 됨).
        // 코드 교환 시 이 쿠키 값과 code에 묶인 verifier가 일치해야만 토큰이 발급된다.
        Cookie verifierCookie = new Cookie(OAUTH_CODE_VERIFIER_COOKIE, issued.verifier());
        verifierCookie.setHttpOnly(true);
        verifierCookie.setSecure(true);
        verifierCookie.setPath("/");
        verifierCookie.setMaxAge(VERIFIER_COOKIE_MAX_AGE_SECONDS);
        verifierCookie.setAttribute("SameSite", "Lax");
        response.addCookie(verifierCookie);

        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }

        String targetUrl = UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam("code", issued.code())
                .build().toUriString();

        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }
}