package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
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

    @Value("${app.oauth2.redirect-uri}")
    private String redirectUri;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        CustomOAuth2User oAuth2User = (CustomOAuth2User) authentication.getPrincipal();
        User user = oAuth2User.getUser();

        TokenResponse tokens = authService.issueTokens(user.getId());

        // 우리 서비스는 JWT로만 인증한다. oauth2Login()이 만들어둔 세션 기반 인증을
        // 그대로 두면, 같은 브라우저가 JWT 없이도 세션 쿠키만으로 인증된 것처럼
        // 통과될 수 있고, 세션에 남은 principal 타입(CustomOAuth2User)이
        // JwtAuthenticationFilter가 넣는 타입(Long)과 달라 컨트롤러에서
        // 예기치 못한 오류가 날 수 있다. 토큰 발급 직후 세션을 무효화해
        // 이후 요청은 반드시 JWT로만 인증되도록 한다.
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }

        String targetUrl = UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam("accessToken", tokens.accessToken())
                .queryParam("refreshToken", tokens.refreshToken())
                .build().toUriString();

        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }
}