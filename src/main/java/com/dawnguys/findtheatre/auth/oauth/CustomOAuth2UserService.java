package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    private final UserRepository userRepository;

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = super.loadUser(userRequest);

        String registrationId = userRequest.getClientRegistration().getRegistrationId();
        AuthProvider provider = AuthProvider.valueOf(registrationId.toUpperCase());

        Map<String, Object> attributes = oAuth2User.getAttributes();
        String providerId = extractProviderId(provider, attributes);
        String email = extractEmail(provider, attributes);

        User user = findOrCreateUser(provider, providerId, email);

        return new CustomOAuth2User(user, attributes);
    }

    private User findOrCreateUser(AuthProvider provider, String providerId, String email) {
        Optional<User> existingUser = userRepository.findByProviderAndProviderId(provider, providerId);
        if (existingUser.isPresent()) {
            return existingUser.get();
        }
        rejectIfEmailAlreadyUsed(email);
        return saveNewUser(new User(email, provider, providerId));
    }

    private void rejectIfEmailAlreadyUsed(String email) {
        if (email == null) {
            return;
        }
        userRepository.findByEmail(email).ifPresent(user -> {
            throw duplicateEmailException(user);
        });
    }

    private OAuth2AuthenticationException duplicateEmailException(User existingUser) {
        return new OAuth2AuthenticationException(
                new OAuth2Error("duplicate_email", existingUser.getProvider().name(), null),
                "이미 다른 방식으로 가입된 이메일입니다. 가입 시 이용한 방법으로 로그인해주세요.");
    }

    private User saveNewUser(User user) {
        try {
            return userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            Optional<User> sameIdentity = userRepository.findByProviderAndProviderId(
                    user.getProvider(), user.getProviderId());
            if (sameIdentity.isPresent()) {
                return sameIdentity.get();
            }
            if (user.getEmail() != null) {
                Optional<User> sameEmail = userRepository.findByEmail(user.getEmail());
                if (sameEmail.isPresent()) {
                    throw duplicateEmailException(sameEmail.get());
                }
            }
            throw new OAuth2AuthenticationException("로그인 처리 중 오류가 발생했습니다.");
        }
    }

    private String extractEmail(AuthProvider provider, Map<String, Object> attributes) {
        if (provider == AuthProvider.GOOGLE) {
            Object emailAttr = attributes.get("email");
            Object emailVerified = attributes.get("email_verified");
            if (emailAttr instanceof String email && !email.isBlank()
                    && Boolean.TRUE.equals(emailVerified)) {
                return EmailNormalizer.normalize(email);
            }
            return null;
        }
        if (provider == AuthProvider.KAKAO) {
            Object kakaoAccount = attributes.get("kakao_account");
            if (kakaoAccount instanceof Map<?, ?> accountMap) {
                Object email = accountMap.get("email");
                Object isEmailVerified = accountMap.get("is_email_verified");
                Object isEmailValid = accountMap.get("is_email_valid");
                if (email instanceof String emailStr && !emailStr.isBlank()
                        && Boolean.TRUE.equals(isEmailVerified)
                        && Boolean.TRUE.equals(isEmailValid)) {
                    return EmailNormalizer.normalize(emailStr);
                }
            }
            return null;
        }
        throw new OAuth2AuthenticationException("지원하지 않는 로그인 제공자입니다.");
    }

    private String extractProviderId(AuthProvider provider, Map<String, Object> attributes) {
        if (provider == AuthProvider.GOOGLE) {
            if (attributes.get("sub") instanceof String sub && !sub.isBlank()) {
                return sub;
            }
            throw new OAuth2AuthenticationException("사용자 식별 정보를 확인할 수 없습니다.");
        }
        if (provider == AuthProvider.KAKAO) {
            Object id = attributes.get("id");
            if (id == null) {
                throw new OAuth2AuthenticationException("사용자 식별 정보를 확인할 수 없습니다.");
            }
            return String.valueOf(id);
        }
        throw new OAuth2AuthenticationException("지원하지 않는 로그인 제공자입니다.");
    }
}