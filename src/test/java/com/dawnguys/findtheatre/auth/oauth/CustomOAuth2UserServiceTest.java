package com.dawnguys.findtheatre.auth.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CustomOAuth2UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CustomOAuth2UserService customOAuth2UserService;

    @Test
    void 기존_식별자가_있으면_그대로_재사용한다() {
        User existing = new User("user@gmail.com", AuthProvider.GOOGLE, "google-123");
        when(userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-123"))
                .thenReturn(Optional.of(existing));

        User result = ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                "findOrCreateUser", AuthProvider.GOOGLE, "google-123", "user@gmail.com");

        assertThat(result).isSameAs(existing);
        verify(userRepository, never()).save(any());
    }

    @Test
    void 이미_다른_방식으로_가입된_이메일이면_provider를_포함해_거부한다() {
        User existing = new User("user@gmail.com", AuthProvider.LOCAL, null);
        when(userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-123"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmail("user@gmail.com")).thenReturn(Optional.of(existing));

        OAuth2AuthenticationException ex = catchThrowableOfType(
                () -> ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                        "findOrCreateUser", AuthProvider.GOOGLE, "google-123", "user@gmail.com"),
                OAuth2AuthenticationException.class);

        assertThat(ex.getError().getErrorCode()).isEqualTo("duplicate_email");
        assertThat(ex.getError().getDescription()).isEqualTo("LOCAL");
        verify(userRepository, never()).save(any());
    }

    @Test
    void 신규_가입이면_새로_저장한다() {
        when(userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-999"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmail("new@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User result = ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                "findOrCreateUser", AuthProvider.GOOGLE, "google-999", "new@gmail.com");

        assertThat(result.getEmail()).isEqualTo("new@gmail.com");
        assertThat(result.getProvider()).isEqualTo(AuthProvider.GOOGLE);
    }

    @Test
    void 동시_가입_레이스_동일_식별자는_기존_계정을_재사용한다() {
        User winner = new User("race@gmail.com", AuthProvider.GOOGLE, "google-1");
        when(userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(userRepository.findByEmail("race@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenThrow(new DataIntegrityViolationException("dup"));

        User result = ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                "findOrCreateUser", AuthProvider.GOOGLE, "google-1", "race@gmail.com");

        assertThat(result).isSameAs(winner);
    }

    @Test
    void 동시_가입_레이스_동일_이메일_다른_provider면_duplicate_email로_전환한다() {
        User winner = new User("race2@gmail.com", AuthProvider.KAKAO, "kakao-1");
        when(userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-2"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmail("race2@gmail.com"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(userRepository.save(any(User.class))).thenThrow(new DataIntegrityViolationException("dup"));

        OAuth2AuthenticationException ex = catchThrowableOfType(
                () -> ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                        "findOrCreateUser", AuthProvider.GOOGLE, "google-2", "race2@gmail.com"),
                OAuth2AuthenticationException.class);

        assertThat(ex.getError().getErrorCode()).isEqualTo("duplicate_email");
        assertThat(ex.getError().getDescription()).isEqualTo("KAKAO");
    }

    @Test
    void 구글_이메일_미검증이면_이메일없이_처리한다() {
        Map<String, Object> attributes = Map.of(
                "email", "unverified@gmail.com",
                "email_verified", false);

        String email = ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                "extractEmail", AuthProvider.GOOGLE, attributes);

        assertThat(email).isNull();
    }

    @Test
    void 카카오_이메일_유효하지않으면_이메일없이_처리한다() {
        Map<String, Object> kakaoAccount = Map.of(
                "email", "someone@kakao.com",
                "is_email_verified", true,
                "is_email_valid", false);
        Map<String, Object> attributes = Map.of("kakao_account", kakaoAccount);

        String email = ReflectionTestUtils.invokeMethod(customOAuth2UserService,
                "extractEmail", AuthProvider.KAKAO, attributes);

        assertThat(email).isNull();
    }
}