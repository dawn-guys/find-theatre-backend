package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserOAuthAccount;
import com.dawnguys.findtheatre.user.UserOAuthAccountRepository;
import com.dawnguys.findtheatre.user.UserRepository;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    private final UserRepository userRepository;
    private final UserOAuthAccountRepository userOAuthAccountRepository;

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

    // 구글/카카오 구분 없이 동일한 정책: 이미 이 provider+providerId로 연동된 계정이 있으면
    // 그대로 로그인. 없는데 이메일이 다른 계정과 겹치면(이메일은 provider가 검증한 것만 신뢰 —
    // extractEmail 참고) 비밀번호 확인 없이 바로 연동한다. 이메일 소유권 검증은 이미
    // OAuth 제공자가 한 것으로 신뢰하고, 이 앱의 "비밀번호 찾기" 기능도 동일한 신뢰 전제를
    // 깔고 있어 일관된 정책이다.
    private User findOrCreateUser(AuthProvider provider, String providerId, String email) {
        Optional<UserOAuthAccount> existingAccount = userOAuthAccountRepository.findByProviderAndProviderId(provider,
                providerId);
        if (existingAccount.isPresent()) {
            return existingAccount.get().getUser();
        }

        if (email != null) {
            Optional<User> existingUser = userRepository.findByEmail(email);
            if (existingUser.isPresent()) {
                User existing = existingUser.get();
                linkOAuthAccount(existing, provider, providerId);
                return existing;
            }
        }

        User newUser = saveNewUser(new User(email, provider, providerId));
        linkOAuthAccount(newUser, provider, providerId);
        return newUser;
    }

    private void linkOAuthAccount(User user, AuthProvider provider, String providerId) {
        try {
            userOAuthAccountRepository.save(new UserOAuthAccount(user, provider, providerId));
        } catch (DataIntegrityViolationException e) {
            // 동시 요청으로 같은 provider+providerId가 이미 연동된 것으로 간주하고 무시한다.
            log.warn("소셜 계정 연동 중 제약조건 충돌(동시 요청으로 간주): provider={}, userId={}",
                    provider, user.getId(), e);
        }
    }

    private User saveNewUser(User user) {
        try {
            return userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            log.warn("소셜 로그인 사용자 저장 중 제약조건 충돌(동시 요청으로 간주하고 재조회): provider={}, email={}",
                    user.getProvider(), user.getEmail(), e);
            if (user.getProvider() == AuthProvider.GOOGLE) {
                return userRepository.findByEmail(user.getEmail())
                        .orElseThrow(() -> new OAuth2AuthenticationException("로그인 처리 중 오류가 발생했습니다."));
            }
            return userRepository.findByProviderAndProviderId(user.getProvider(), user.getProviderId())
                    .orElseThrow(() -> new OAuth2AuthenticationException("로그인 처리 중 오류가 발생했습니다."));
        }
    }

    private String extractEmail(AuthProvider provider, Map<String, Object> attributes) {
        if (provider == AuthProvider.GOOGLE) {
            String email = (String) attributes.get("email");
            if (email == null || email.isBlank()) {
                throw new OAuth2AuthenticationException("이메일 정보를 확인할 수 없습니다.");
            }
            return EmailNormalizer.normalize(email);
        }

        if (provider == AuthProvider.KAKAO) {
            Object kakaoAccount = attributes.get("kakao_account");
            if (kakaoAccount instanceof Map<?, ?> accountMap) {
                Object email = accountMap.get("email");
                Object isEmailVerified = accountMap.get("is_email_verified");
                if (email instanceof String emailStr && !emailStr.isBlank()
                        && Boolean.TRUE.equals(isEmailVerified)) {
                    return EmailNormalizer.normalize(emailStr);
                }
            }
            return null;
        }

        throw new OAuth2AuthenticationException("지원하지 않는 로그인 제공자입니다.");
    }

    private String extractProviderId(AuthProvider provider, Map<String, Object> attributes) {
        if (provider == AuthProvider.GOOGLE) {
            return (String) attributes.get("sub");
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