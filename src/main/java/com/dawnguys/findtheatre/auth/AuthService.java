package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
    private static final String LOGIN_ATTEMPT_GLOBAL_IP_PREFIX = "login-attempt:global-ip:";
    private static final String LOGIN_LOCK_GLOBAL_IP_PREFIX = "login-lock:global-ip:";
    private static final int MAX_LOGIN_ATTEMPTS_PER_IP = 5;
    private static final int MAX_LOGIN_ATTEMPTS_PER_EMAIL = 15;
    private static final int MAX_LOGIN_ATTEMPTS_PER_GLOBAL_IP = 30;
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
        String globalIpLockKey = LOGIN_LOCK_GLOBAL_IP_PREFIX + clientIp;

        if (Boolean.TRUE.equals(redisTemplate.hasKey(ipLockKey))
                || Boolean.TRUE.equals(redisTemplate.hasKey(emailLockKey))
                || Boolean.TRUE.equals(redisTemplate.hasKey(globalIpLockKey))) {
            throw new BusinessException(ErrorCode.LOGIN_LOCKED);
        }

        Optional<User> userOptional = userRepository.findByEmail(email);

        if (userOptional.isEmpty() || userOptional.get().getPassword() == null) {
            passwordEncoder.matches(request.password(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(email, ipAttemptKey, clientIp);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        User user = userOptional.get();
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            recordLoginFailure(email, ipAttemptKey, clientIp);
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

    /**
     * OAuth2 로그인 성공 후, 프론트엔드로 리다이렉트할 때 URL에 실어 보낼 1회용 code를 발급한다.
     *
     * 보안: code만으로는 교환이 안 되도록 verifier를 함께 발급한다. code는 URL에 노출되지만
     * (브라우저 히스토리/프록시 로그/Referer로 샐 수 있음), verifier는 HttpOnly 쿠키로만
     * 전달되므로 code만 탈취한 제3자는 토큰을 받아갈 수 없다(PKCE와 동일한 아이디어).
     */
    public OAuthCodeIssueResult issueOAuthCode(Long userId) {
        String code = UUID.randomUUID().toString();
        String verifier = UUID.randomUUID().toString();
        String key = OAUTH_CODE_PREFIX + code;
        String value = userId + ":" + verifier;
        redisTemplate.opsForValue().set(key, value, OAUTH_CODE_EXPIRATION);
        return new OAuthCodeIssueResult(code, verifier);
    }

    /**
     * code와 verifier가 모두 일치해야 토큰을 발급한다. 둘 중 하나라도 틀리거나,
     * 만료/이미 사용된 code면 거부한다.
     *
     * 보안: get과 delete를 각각 호출하면 그 사이의 짧은 틈에 동시에 들어온 두 요청이
     * 둘 다 값을 읽어가는 TOCTOU 레이스 컨디션이 생길 수 있다(같은 code가 2번 소비됨).
     * Redis의 GETDEL(원자적 조회+삭제)에 대응하는 getAndDelete()로 이를 막는다.
     */
    public TokenResponse exchangeOAuthCode(String code, String verifier) {
        String key = OAUTH_CODE_PREFIX + code;
        String value = redisTemplate.opsForValue().getAndDelete(key);

        if (value == null || verifier == null) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        String[] parts = value.split(":", 2);
        if (parts.length != 2 || !constantTimeEquals(parts[1], verifier)) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        Long id = Long.valueOf(parts[0]);
        markLoggedInNow(id);
        return issueTokens(id);
    }

    // 타이밍 공격 방지를 위한 상수 시간 문자열 비교
    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    public record OAuthCodeIssueResult(String code, String verifier) {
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

    private void recordLoginFailure(String email, String ipAttemptKey, String clientIp) {
        incrementAndLockIfExceeded(LOGIN_ATTEMPT_PREFIX + "ip:" + ipAttemptKey,
                LOGIN_LOCK_PREFIX + "ip:" + ipAttemptKey, MAX_LOGIN_ATTEMPTS_PER_IP);
        incrementAndLockIfExceeded(LOGIN_ATTEMPT_PREFIX + "email:" + email,
                LOGIN_LOCK_PREFIX + "email:" + email, MAX_LOGIN_ATTEMPTS_PER_EMAIL);
        // email과 무관하게 이 IP 자체의 전체 실패 횟수를 센다.
        // (email별 카운터만 있으면, 한 IP가 서로 다른 이메일 여러 개를
        // 각각 임계치 미만으로만 시도하는 크리덴셜 스터핑을 못 막는다.)
        incrementAndLockIfExceeded(LOGIN_ATTEMPT_GLOBAL_IP_PREFIX + clientIp,
                LOGIN_LOCK_GLOBAL_IP_PREFIX + clientIp, MAX_LOGIN_ATTEMPTS_PER_GLOBAL_IP);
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