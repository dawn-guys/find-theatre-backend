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
        // 구글은 이메일로 자동 연동, 카카오는 providerId로 식별
        if (provider == AuthProvider.GOOGLE) {
            return userRepository.findByEmail(email)
                    .orElseGet(() -> saveNewUser(new User(email, provider, providerId)));
        }

        Optional<User> existingUser = userRepository.findByProviderAndProviderId(provider, providerId);
        if (existingUser.isPresent()) {
            return existingUser.get();
        }

        // 이메일이 이미 다른 계정(LOCAL/GOOGLE)에서 쓰이고 있으면 저장 전에 미리 차단.
        // 프론트가 실패 사유를 구분해서 안내할 수 있도록 errorCode를 명시적으로 부여한다.
        if (email != null && userRepository.findByEmail(email).isPresent()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("duplicate_email"),
                    "이미 다른 방식으로 가입된 이메일입니다. 가입 시 이용한 방법으로 로그인해주세요.");
        }

        return saveNewUser(new User(email, provider, providerId));
    }

    // 동시에 같은 식별자로 최초 가입이 겹치면(예: 사용자가 두 탭에서 동시 로그인),
    // 두 번째 저장 시도가 UNIQUE 제약에 걸려DataIntegrityViolationException이
    // 발생할 수 있다. 이 예외는 Controller 밖(필터 단계)에서 나기 때문에
    // GlobalExceptionHandler가 잡지 못한다.여기서 직접 잡아서, 먼저 저장에
    // 성공한 계정을 다시 조회해 그대로 로그인시킨다.
    private User saveNewUser(User user) {
        try {
            return userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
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
            // 카카오는 이메일이 있어도 검증되지 않았을 수 있다(사용자가 카카오 로그인
            // 과정에서 직접 입력한 경우 등).검증되지 않은 이메일을 신뢰하면, 타인의
            // 이메일을 입력해 그 사람의 정상가입을 방해하는 데 악용될 수 있어
            // is_email_verified가 true인 경우에만 사용한다.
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
            // 카카오의 사용자 고유 ID는 최상위 "id" 필드에 Long 타입으로 내려온다.
            Object id = attributes.get("id");
            if (id == null) {
                throw new OAuth2AuthenticationException("사용자 식별 정보를 확인할 수 없습니다.");
            }
            return String.valueOf(id);
        }
        throw new OAuth2AuthenticationException("지원하지 않는 로그인 제공자입니다.");
    }
}