package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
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
        String email = extractEmail(provider, attributes);
        String providerId = extractProviderId(provider, attributes);

        User user = findOrCreateUser(email, provider, providerId);

        return new CustomOAuth2User(user, attributes);
    }

    // 동시에 같은 이메일로 최초 가입이 겹치면(예: 사용자가 두 탭에서 동시 로그인),
    // 두 번째 저장 시도가 email UNIQUE 제약에 걸려 DataIntegrityViolationException이
    // 발생할 수 있다. 이 예외는 Controller 밖(필터 단계)에서 나기 때문에
    // GlobalExceptionHandler가 잡지 못한다. 여기서 직접 잡아서, 먼저 저장에
    // 성공한 계정을 다시 조회해 그대로 로그인시킨다.
    private User findOrCreateUser(String email, AuthProvider provider, String providerId) {
        return userRepository.findByEmail(email)
                .orElseGet(() -> {
                    try {
                        return userRepository.save(new User(email, provider, providerId));
                    } catch (DataIntegrityViolationException e) {
                        return userRepository.findByEmail(email)
                                .orElseThrow(() -> new OAuth2AuthenticationException("로그인 처리 중 오류가 발생했습니다."));
                    }
                });
    }

private String extractEmail(AuthProvider provider, Map<String, Object> attributes) {
    if (provider == AuthProvider.GOOGLE) {
        String email = (String) attributes.get("email");
        if (email == null || email.isBlank()) {
            throw new OAuth2AuthenticationException("이메일 정보를 확인할 수 없습니다.");
        }
        // EmailNormalizer는 fix/security-hardening 브랜치에서 만들어졌고,
        // 아직 main에 머지되지 않아 이 브랜치에는 없다. main 병합 후
        // EmailNormalizer.normalize(email)로 교체 예정.
        return email.toLowerCase();
    }
    throw new OAuth2AuthenticationException("지원하지 않는 로그인 제공자입니다.");
}

    private String extractProviderId(AuthProvider provider, Map<String, Object> attributes) {
        if (provider == AuthProvider.GOOGLE) {
            return (String) attributes.get("sub");
        }
        throw new OAuth2AuthenticationException("지원하지 않는 로그인 제공자입니다.");
    }
}