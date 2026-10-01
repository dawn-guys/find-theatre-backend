package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.common.util.EmailNormalizer;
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
    private static final String LOGIN_ATTEMPT_PREFIX = "login-attempt:";
    private static final String LOGIN_LOCK_PREFIX = "login-lock:";
    private static final int MAX_LOGIN_ATTEMPTS_PER_IP = 5;
    private static final int MAX_LOGIN_ATTEMPTS_PER_EMAIL = 15;
    private static final long LOGIN_ATTEMPT_WINDOW_MINUTES = 5;
    private static final long LOGIN_LOCK_MINUTES = 5;
    private static final String DUMMY_PASSWORD_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisTemplate<String, String> redisTemplate;

    @Value("${jwt.refresh-token-expiration}")
    private long refreshTokenExpiration;

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request, String clientIp) {
        String email = EmailNormalizer.normalize(request.email());
        String ipAttemptKey = email + ":" + clientIp;
        String ipLockKey = LOGIN_LOCK_PREFIX + "ip:" + ipAttemptKey;
        String emailLockKey = LOGIN_LOCK_PREFIX + "email:" + email;

        if (Boolean.TRUE.equals(redisTemplate.hasKey(ipLockKey))
                || Boolean.TRUE.equals(redisTemplate.hasKey(emailLockKey))) {
            throw new BusinessException(ErrorCode.LOGIN_LOCKED);
        }

        Optional<User> userOptional = userRepository.findByEmail(email);

        if (userOptional.isEmpty() || userOptional.get().getPassword() == null) {
            passwordEncoder.matches(request.password(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(email, ipAttemptKey);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        User user = userOptional.get();
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            recordLoginFailure(email, ipAttemptKey);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        clearLoginFailures(email, ipAttemptKey);
        markLoggedInNow(user.getId());
        return issueTokens(user.getId());
    }

    public TokenResponse issueTokens(Long userId) {
        String accessToken = jwtTokenProvider.createAccessToken(userId);
        String refreshToken = jwtTokenProvider.createRefreshToken(userId);

        String key = REFRESH_TOKEN_PREFIX + userId;
        redisTemplate.opsForValue().set(key, refreshToken, Duration.ofMillis(refreshTokenExpiration));

        return new TokenResponse(accessToken, refreshToken);
    }

    public String issueOAuthCode(Long userId) {
        String code = UUID.randomUUID().toString();
        String key = OAUTH_CODE_PREFIX + code;
        redisTemplate.opsForValue().set(key, String.valueOf(userId), OAUTH_CODE_EXPIRATION);
        return code;
    }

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

    private void markLoggedInNow(Long userId) {
        String key = LAST_LOGIN_PREFIX + userId;
        long nowInSeconds = System.currentTimeMillis() / 1000;
        redisTemplate.opsForValue().set(key, String.valueOf(nowInSeconds),
                Duration.ofMillis(refreshTokenExpiration));
    }

    public boolean isTokenIssuedBeforeLastLogin(Long userId, Date issuedAt) {
        String key = LAST_LOGIN_PREFIX + userId;
        String lastLoginSeconds = redisTemplate.opsForValue().get(key);

        if (lastLoginSeconds == null) {
            return false;
        }

        long issuedAtSeconds = issuedAt.getTime() / 1000;
        return issuedAtSeconds < Long.parseLong(lastLoginSeconds);
    }

    private void recordLoginFailure(String email, String ipAttemptKey) {
        incrementAndLockIfExceeded(LOGIN_ATTEMPT_PREFIX + "ip:" + ipAttemptKey,
                LOGIN_LOCK_PREFIX + "ip:" + ipAttemptKey, MAX_LOGIN_ATTEMPTS_PER_IP);
        incrementAndLockIfExceeded(LOGIN_ATTEMPT_PREFIX + "email:" + email,
                LOGIN_LOCK_PREFIX + "email:" + email, MAX_LOGIN_ATTEMPTS_PER_EMAIL);
    }

    private void incrementAndLockIfExceeded(String attemptKey, String lockKey, int maxAttempts) {
        Long attempts = redisTemplate.opsForValue().increment(attemptKey);
        redisTemplate.expire(attemptKey, Duration.ofMinutes(LOGIN_ATTEMPT_WINDOW_MINUTES));

        if (attempts != null && attempts >= maxAttempts) {
            redisTemplate.opsForValue().set(lockKey, "1", Duration.ofMinutes(LOGIN_LOCK_MINUTES));
            redisTemplate.delete(attemptKey);
        }
    }

    private void clearLoginFailures(String email, String ipAttemptKey) {
        redisTemplate.delete(LOGIN_ATTEMPT_PREFIX + "ip:" + ipAttemptKey);
        redisTemplate.delete(LOGIN_ATTEMPT_PREFIX + "email:" + email);
    }

    public void logout(Long userId) {
        String key = REFRESH_TOKEN_PREFIX + userId;
        redisTemplate.delete(key);
        markLoggedInNow(userId);
    }

    public TokenResponse refresh(RefreshTokenRequest request) {
        String refreshToken = request.refreshToken();

        if (!jwtTokenProvider.validateToken(refreshToken) || jwtTokenProvider.isAccessToken(refreshToken)) {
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