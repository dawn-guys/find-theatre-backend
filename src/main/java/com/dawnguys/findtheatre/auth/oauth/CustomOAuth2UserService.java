package com.dawnguys.findtheatre.auth.oauth;

import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserOAuthAccount;
import com.dawnguys.findtheatre.user.UserOAuthAccountRepository;
import com.dawnguys.findtheatre.user.UserRepository;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    // 구글이 직접 발급/관리하며 타인에게 재할당하지 않는 도메인만 "자동연동 신뢰 가능"으로 본다.
    // 회사/학교 등 외부(Workspace) 도메인은 email_verified=true여도 도메인 관리자가 추후
    // 다른 사람에게 같은 주소를 재할당할 수 있어 소유권을 보증하지 않는다.
    private static final Set<String> GOOGLE_TRUSTED_EMAIL_DOMAINS = Set.of("gmail.com", "googlemail.com");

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

    // 1) 이미 이 provider+providerId로 연동된 계정이 있으면 그대로 로그인.
    // 2) 없는데 이메일이 다른 계정과 겹치면, 그 이메일이 "지금도 같은 사람 소유"라고
    // 신뢰할 수 있는 경우(isEmailTrustedForAutoLink)에만 비밀번호 확인 없이 자동 연동한다.
    // 신뢰할 수 없는 경우(예: 구글 외부 도메인, 카카오 전체)는 자동연동 대신
    // 기존 계정으로 직접 로그인 후 연동하도록 안내한다.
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

                if (!isEmailTrustedForAutoLink(provider, email)) {
                    throw new OAuth2AuthenticationException(
                            "이미 가입된 이메일입니다. 기존 계정으로 로그인한 뒤 설정에서 소셜 계정을 연동해주세요.");
                }

                linkOAuthAccount(existing, provider, providerId);
                return existing;
            }
        }

        User newUser = saveNewUser(new User(email, provider, providerId));
        linkOAuthAccount(newUser, provider, providerId);
        return newUser;
    }

    // 리뷰 코멘트 반영: email_verified(+카카오의 is_email_valid)가 참이어도
    // "현재도 그 사람 소유"까지는 보증하지 않는 경우가 있어, 자동연동 가능 여부를
    // provider별로 별도 판단한다.
    // - 구글: gmail.com/googlemail.com처럼 구글이 재할당하지 않는 도메인만 신뢰.
    // - 카카오: 소유권 이전 경로를 구글만큼 명확히 배제할 수 없어 당분간 자동연동 대상에서 제외.
    // (필요하면 추후 "본인 확인(비밀번호/이메일 재인증)" 플로우를 별도로 추가해 완화)
    private boolean isEmailTrustedForAutoLink(AuthProvider provider, String email) {
        if (provider == AuthProvider.GOOGLE) {
            int atIndex = email.lastIndexOf('@');
            String domain = atIndex >= 0 ? email.substring(atIndex + 1).toLowerCase() : "";
            return GOOGLE_TRUSTED_EMAIL_DOMAINS.contains(domain);
        }
        return false;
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
                Object isEmailValid = accountMap.get("is_email_valid");
                // 카카오는 is_email_verified(본인인증 여부)만으로는 부족하고,
                // is_email_valid(현재도 유효한 이메일인지)까지 둘 다 참이어야 신뢰한다.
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