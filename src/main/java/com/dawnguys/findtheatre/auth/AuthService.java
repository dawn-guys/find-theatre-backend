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
    private static final String LOGIN_ATTEMPT_PREFIX = "login-attempt:";
    private static final String LOGIN_LOCK_PREFIX = "login-lock:";
    // "이메일+IP" 조합 기준 잠금. 같은 IP에서 같은 계정을 반복 공격하는 걸 막는다.
    private static final int MAX_LOGIN_ATTEMPTS_PER_IP = 5;
    // 이메일 단독(IP 무관) 기준 잠금. 공격자가 여러 IP(봇넷, VPN 등)로 분산해서 공격하면
    // IP별 카운트가 나뉘어 위 제한을 우회할 수 있어서, IP와 무관하게 계정 전체로도 합산한다.
    private static final int MAX_LOGIN_ATTEMPTS_PER_EMAIL = 15;
    private static final long LOGIN_ATTEMPT_WINDOW_MINUTES = 5;
    private static final long LOGIN_LOCK_MINUTES = 5;
    // 존재하지 않는 이메일일 때도 이 더미 해시와 비교 연산을 수행해, 비밀번호 비교에
    // 걸리는 시간만큼은 항상 소모한다 - 응답시간 차이로 계정 존재 여부가 새는 것을 막는다.
    private static final String DUMMY_PASSWORD_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisTemplate<String, String> redisTemplate;

    @Value("${jwt.refresh-token-expiration}")
    private long refreshTokenExpiration;

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request, String clientIp) {
        String ipAttemptKey = request.email() + ":" + clientIp;
        String ipLockKey = LOGIN_LOCK_PREFIX + "ip:" + ipAttemptKey;
        String emailLockKey = LOGIN_LOCK_PREFIX + "email:" + request.email();

        if (Boolean.TRUE.equals(redisTemplate.hasKey(ipLockKey))
                || Boolean.TRUE.equals(redisTemplate.hasKey(emailLockKey))) {
            throw new BusinessException(ErrorCode.LOGIN_LOCKED);
        }

        Optional<User> userOptional = userRepository.findByEmail(request.email());

        if (userOptional.isEmpty() || userOptional.get().getPassword() == null) {
            passwordEncoder.matches(request.password(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(request.email(), ipAttemptKey);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        User user = userOptional.get();
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            recordLoginFailure(request.email(), ipAttemptKey);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        clearLoginFailures(request.email(), ipAttemptKey);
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

    private void recordLoginFailure(String email, String ipAttemptKey) {
        incrementAndLockIfExceeded(LOGIN_ATTEMPT_PREFIX + "ip:" + ipAttemptKey,
                LOGIN_LOCK_PREFIX + "ip:" + ipAttemptKey, MAX_LOGIN_ATTEMPTS_PER_IP);
        // IP와 무관하게 계정 전체로도 실패 횟수를 합산해서, 여러 IP로 나눠 공격해도
        // 결국 이 계정 자체가 잠기도록 한다.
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