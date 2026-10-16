package com.dawnguys.findtheatre.auth.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

@ExtendWith(MockitoExtension.class)
class PkceAuthorizationRequestResolverTest {

    private static final String SESSION_KEY = PkceAuthorizationRequestResolver.CODE_CHALLENGE_SESSION_KEY;
    private static final String PARAM = PkceAuthorizationRequestResolver.CODE_CHALLENGE_PARAM;
    // 43자 base64url (RFC 7636 부록 B 예시)
    private static final String VALID_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    @Mock
    private OAuth2AuthorizationRequestResolver delegate;

    private PkceAuthorizationRequestResolver resolver;

    private final OAuth2AuthorizationRequest authorizationRequest = OAuth2AuthorizationRequest.authorizationCode()
            .authorizationUri("https://accounts.example.com/auth")
            .clientId("client-id")
            .redirectUri("http://localhost:8080/login/oauth2/code/google")
            .state("state")
            .build();

    @BeforeEach
    void setUp() {
        resolver = new PkceAuthorizationRequestResolver(delegate);
    }

    @Test
    void 정상_challenge가_오면_세션에_저장된다() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(PARAM, VALID_CHALLENGE);
        when(delegate.resolve(request)).thenReturn(authorizationRequest);

        OAuth2AuthorizationRequest result = resolver.resolve(request);

        assertThat(result).isSameAs(authorizationRequest);
        assertThat(request.getSession().getAttribute(SESSION_KEY)).isEqualTo(VALID_CHALLENGE);
    }

    @Test
    void registrationId를_받는_오버로드도_challenge를_저장한다() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(PARAM, VALID_CHALLENGE);
        when(delegate.resolve(request, "google")).thenReturn(authorizationRequest);

        OAuth2AuthorizationRequest result = resolver.resolve(request, "google");

        assertThat(result).isSameAs(authorizationRequest);
        assertThat(request.getSession().getAttribute(SESSION_KEY)).isEqualTo(VALID_CHALLENGE);
    }

    @Test
    void challenge가_없으면_이전에_저장된_값을_지운다() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SESSION_KEY, "old-challenge");
        request.setSession(session);
        when(delegate.resolve(request)).thenReturn(authorizationRequest);

        resolver.resolve(request);

        assertThat(session.getAttribute(SESSION_KEY)).isNull();
    }

    @Test
    void 형식이_틀린_challenge는_저장하지_않고_이전_값도_지운다() {
        String[] invalidChallenges = {
                "too-short",
                VALID_CHALLENGE + "x", // 44자
                "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw+cM", // base64url이 아닌 문자(+)
                "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw=cM" // 패딩 문자(=)
        };

        for (String invalid : invalidChallenges) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpSession session = new MockHttpSession();
            session.setAttribute(SESSION_KEY, "old-challenge");
            request.setSession(session);
            request.setParameter(PARAM, invalid);
            when(delegate.resolve(request)).thenReturn(authorizationRequest);

            resolver.resolve(request);

            assertThat(session.getAttribute(SESSION_KEY))
                    .as("형식이 틀린 challenge: %s", invalid)
                    .isNull();
        }
    }

    @Test
    void 로그인_시작_요청이_아니면_세션을_건드리지_않는다() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(PARAM, VALID_CHALLENGE);
        when(delegate.resolve(request)).thenReturn(null);

        OAuth2AuthorizationRequest result = resolver.resolve(request);

        assertThat(result).isNull();
        assertThat(request.getSession(false)).isNull();
    }
}