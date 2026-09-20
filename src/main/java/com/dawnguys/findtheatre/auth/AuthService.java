package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.time.Duration;
import java.util.Optional;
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
    private static final String LOGIN_ATTEMPT_PREFIX = "login-attempt:";
    private static final String LOGIN_LOCK_PREFIX = "login-lock:";
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final long LOGIN_ATTEMPT_WINDOW_MINUTES = 5;
    private static final long LOGIN_LOCK_MINUTES = 5;
    // 존재하지 않는 이메일일 때도 이 더미 해시와 비교 연산을 수행해, 비밀번호 비교에
    // 걸리는 시간만큼은 항상 소모한다 - 응답 시간 차이로 계정 존재 여부가 새는 것을 막는다.
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisTemplate<String, String> redisTemplate;

    @Value("${jwt.refresh-token-expiration}")
    private long refreshTokenExpiration;

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request, String clientIp) {
        String attemptKeyBase = request.email() + ":" + clientIp;
        String lockKey = LOGIN_LOCK_PREFIX + attemptKeyBase;

        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockKey))) {
            throw new BusinessException(ErrorCode.LOGIN_LOCKED);
        }

        Optional<User> userOptional = userRepository.findByEmail(request.email());

        if (userOptional.isEmpty()) {
            // 존재하지 않는 이메일도 비밀번호가 있는 것처럼 비교 연산을 수행해 응답 시간을
            // 맞춘다. 결과는 버리고 항상 실패로 처리한다.
            passwordEncoder.matches(request.password(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(attemptKeyBase);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        User user = userOptional.get();
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            recordLoginFailure(attemptKeyBase);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        clearLoginFailures(attemptKeyBase);

        String accessToken = jwtTokenProvider.createAccessToken(user.getId());
        String refreshToken = jwtTokenProvider.createRefreshToken(user.getId());

        String key = REFRESH_TOKEN_PREFIX + user.getId();
        redisTemplate.opsForValue().set(key, refreshToken, Duration.ofMillis(refreshTokenExpiration));

        return new TokenResponse(accessToken, refreshToken);
    }

    private void recordLoginFailure(String attemptKeyBase) {
        String attemptKey = LOGIN_ATTEMPT_PREFIX + attemptKeyBase;
        Long attempts = redisTemplate.opsForValue().increment(attemptKey);
        redisTemplate.expire(attemptKey, Duration.ofMinutes(LOGIN_ATTEMPT_WINDOW_MINUTES));

        if (attempts != null && attempts >= MAX_LOGIN_ATTEMPTS) {
            String lockKey = LOGIN_LOCK_PREFIX + attemptKeyBase;
            redisTemplate.opsForValue().set(lockKey, "1", Duration.ofMinutes(LOGIN_LOCK_MINUTES));
            redisTemplate.delete(attemptKey);
        }
    }

    private void clearLoginFailures(String attemptKeyBase) {
        redisTemplate.delete(LOGIN_ATTEMPT_PREFIX + attemptKeyBase);
    }

    public void logout(Long userId) {
        String key = REFRESH_TOKEN_PREFIX + userId;
        redisTemplate.delete(key);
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

        String newAccessToken = jwtTokenProvider.createAccessToken(userId);
        String newRefreshToken = jwtTokenProvider.createRefreshToken(userId);

        redisTemplate.opsForValue().set(key, newRefreshToken, Duration.ofMillis(refreshTokenExpiration));

        return new TokenResponse(newAccessToken, newRefreshToken);
    }
}