package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.time.Duration;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String REFRESH_TOKEN_PREFIX = "refresh:";
    private static final String OAUTH_CODE_PREFIX = "oauth-code:";
    private static final String LAST_LOGIN_PREFIX = "last-login:";
    private static final Duration OAUTH_CODE_EXPIRATION = Duration.ofSeconds(60);

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisTemplate<String, String> redisTemplate;

    @Value("${jwt.refresh-token-expiration}")
    private long refreshTokenExpiration;

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        Optional<User> userOptional = userRepository.findByEmail(request.email());

        if (userOptional.isEmpty() || userOptional.get().getPassword() == null) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        User user = userOptional.get();
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        markLoggedInNow(user.getId());
        return issueTokens(user.getId());
    }

    // 로그인 성공 후 토큰을 발급하고 Redis에 저장하는 로직. 일반 로그인(login)과
    // 소셜 로그인 코드 교환(exchangeOAuthCode)이 동일하게 사용한다.
    // 주의: 이 메서드 자체는 "마지막 로그인 시각"을 갱신하지 않는다. refresh()에서도
    // 같은 메서드를 쓰는데, 토큰 갱신은 "새 로그인"이 아니므로 여기서 시각을 갱신하면
    // 정상적으로 갱신된 자신의 토큰까지 막아버릴 수 있다. 시각 갱신은 실제 로그인
    // 시점(login, exchangeOAuthCode)에서만 markLoggedInNow()로 별도 처리한다.
    public TokenResponse issueTokens(Long userId) {
        String accessToken = jwtTokenProvider.createAccessToken(userId);
        String refreshToken = jwtTokenProvider.createRefreshToken(userId);

        String key = REFRESH_TOKEN_PREFIX + userId;
        redisTemplate.opsForValue().set(key, refreshToken, Duration.ofMillis(refreshTokenExpiration));

        return new TokenResponse(accessToken, refreshToken);
    }

    // 소셜 로그인 성공 시, 진짜 토큰 대신 URL에 실어 보낼 1회용 코드를 발급한다.
    // 코드 발급(여기)과 교환(exchangeOAuthCode)의 Redis 키 접두사가 어긋나지 않도록
    // 반드시 이 클래스 안에서만 관리한다.
    public String issueOAuthCode(Long userId) {
        String code = UUID.randomUUID().toString();
        String key = OAUTH_CODE_PREFIX + code;
        redisTemplate.opsForValue().set(key, String.valueOf(userId), OAUTH_CODE_EXPIRATION);
        return code;
    }

    // 소셜 로그인 성공 시 URL에 실제 토큰 대신 발급된 1회용 코드를, 진짜 토큰으로 교환한다.
    // 코드는 사용 즉시(성공하든 실패하든) 삭제해 재사용을 막는다.
    public TokenResponse exchangeOAuthCode(String code) {
        String key = OAUTH_CODE_PREFIX + code;
        String userId = redisTemplate.opsForValue().get(key);
        redisTemplate.delete(key);

        if (userId == null) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        Long id = Long.valueOf(userId);
        markLoggedInNow(id);
        return issueTokens(id);
    }

    // 이 시점 이전에 발급된 Access Token은 전부 무효로 취급한다("마지막 로그인 시각" 갱신).
    // 새 로그인(비밀번호/소셜)이 일어나거나, 로그아웃할 때만 호출한다.
    // 먼저 시각을 기록한 뒤에 토큰을 발급해야, 방금 로그인한 토큰 자신이
    // 동시에 무효화되는 경계 상황을 피할 수 있다.
    private void markLoggedInNow(Long userId) {
        String key = LAST_LOGIN_PREFIX + userId;
        // JWT의 iat 클레임은 초 단위로 저장된다(밀리초가 버려짐). 여기서도 초 단위로
        // 맞춰야, 로그인 직후 발급된 토큰이 정밀도 차이 때문에 즉시 무효 처리되는
        // 경계 상황을 막을 수 있다.
        long nowInSeconds = System.currentTimeMillis() / 1000;
        redisTemplate.opsForValue().set(key, String.valueOf(nowInSeconds),
                Duration.ofMillis(refreshTokenExpiration));
    }

    // Access Token 발급 시각이 "마지막 로그인 시각"보다 이전이면 무효 처리한다.
    // 기록 자체가 없으면(이 기능 배포 전에 발급된 토큰 등) 제한 없이 통과시킨다.
    public boolean isTokenIssuedBeforeLastLogin(Long userId, Date issuedAt) {
        String key = LAST_LOGIN_PREFIX + userId;
        String lastLoginSeconds = redisTemplate.opsForValue().get(key);

        if (lastLoginSeconds == null) {
            return false;
        }

        long issuedAtSeconds = issuedAt.getTime() / 1000;
        return issuedAtSeconds < Long.parseLong(lastLoginSeconds);
    }

    public void logout(Long userId) {
        String key = REFRESH_TOKEN_PREFIX + userId;
        redisTemplate.delete(key);
        markLoggedInNow(userId);
    }

    public TokenResponse refresh(RefreshTokenRequest request) {
        String refreshToken = request.refreshToken();

        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        Long userId = jwtTokenProvider.getUserId(refreshToken);
        String key = REFRESH_TOKEN_PREFIX + userId;
        String savedToken = redisTemplate.opsForValue().get(key);

        if (savedToken == null || !savedToken.equals(refreshToken)) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        return issueTokens(userId);
    }
}