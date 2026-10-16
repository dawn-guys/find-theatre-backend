package com.dawnguys.findtheatre.auth.oauth;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

/**
 * 소셜 로그인 시작 요청(/oauth2/authorization/{provider}?code_challenge=...)에서 프론트가 보낸
 * code_challenge를 세션에 보관한다. 로그인 성공 핸들러가 이 값을 1회용 code에 묶는다.
 * (소셜 제공자와 주고받는 Spring 자체 PKCE와는 별개다.)
 */
public class PkceAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

    public static final String CODE_CHALLENGE_PARAM = "code_challenge";
    public static final String CODE_CHALLENGE_SESSION_KEY = "oauth.code_challenge";
    // SHA-256 해시를 base64url(패딩 없음)로 인코딩하면 항상 43자
    private static final Pattern CODE_CHALLENGE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private final OAuth2AuthorizationRequestResolver delegate;

    public PkceAuthorizationRequestResolver(OAuth2AuthorizationRequestResolver delegate) {
        this.delegate = delegate;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return remember(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        return remember(request, delegate.resolve(request, clientRegistrationId));
    }

    private OAuth2AuthorizationRequest remember(HttpServletRequest request, OAuth2AuthorizationRequest resolved) {
        if (resolved == null) {
            return null;
        }
        String challenge = request.getParameter(CODE_CHALLENGE_PARAM);
        if (challenge != null && CODE_CHALLENGE_PATTERN.matcher(challenge).matches()) {
            request.getSession().setAttribute(CODE_CHALLENGE_SESSION_KEY, challenge);
        } else {
            // 이전 시도의 값이 남아 다른 로그인에 재사용되지 않도록 비운다.
            request.getSession().removeAttribute(CODE_CHALLENGE_SESSION_KEY);
        }
        return resolved;
    }
}