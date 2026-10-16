package com.dawnguys.findtheatre.auth.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class OAuth2LoginSuccessHandlerTest {

    private static final Long USER_ID = 1L;
    private static final String REDIRECT_URI = "http://localhost:3000/oauth/callback";
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    @Mock
    private AuthService authService;

    @Mock
    private OAuth2ErrorService oAuth2ErrorService;

    private OAuth2LoginSuccessHandler handler;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        handler = new OAuth2LoginSuccessHandler(authService, oAuth2ErrorService);
        ReflectionTestUtils.setField(handler, "redirectUri", REDIRECT_URI);

        User user = new User("test@example.com", AuthProvider.GOOGLE, "google-1");
        ReflectionTestUtils.setField(user, "id", USER_ID);

        authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(new CustomOAuth2User(user, Map.of()));
    }

    @Test
    void challenge가_있으면_code를_발급해_code파라미터로_리다이렉트한다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(PkceAuthorizationRequestResolver.CODE_CHALLENGE_SESSION_KEY, CHALLENGE);
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(authService.issueOAuthCode(USER_ID, CHALLENGE)).thenReturn("code-123");

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(response.getRedirectedUrl()).isEqualTo(REDIRECT_URI + "?code=code-123");
        verify(authService).issueOAuthCode(USER_ID, CHALLENGE);
    }

    @Test
    void 성공하면_세션을_무효화한다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(PkceAuthorizationRequestResolver.CODE_CHALLENGE_SESSION_KEY, CHALLENGE);
        request.setSession(session);
        when(authService.issueOAuthCode(USER_ID, CHALLENGE)).thenReturn("code-123");

        handler.onAuthenticationSuccess(request, new MockHttpServletResponse(), authentication);

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void 세션에_challenge가_없으면_code를_발급하지_않고_error_code로_리다이렉트한다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession());
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(oAuth2ErrorService.issue("social_login_failed", null)).thenReturn("err-1");

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(response.getRedirectedUrl()).isEqualTo(REDIRECT_URI + "?error_code=err-1");
        verify(authService, never()).issueOAuthCode(anyLong(), anyString());
    }

    @Test
    void 세션이_아예_없어도_error_code로_리다이렉트한다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(oAuth2ErrorService.issue("social_login_failed", null)).thenReturn("err-2");

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(response.getRedirectedUrl()).isEqualTo(REDIRECT_URI + "?error_code=err-2");
        verify(authService, never()).issueOAuthCode(anyLong(), anyString());
    }
}