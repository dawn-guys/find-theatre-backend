package com.dawnguys.findtheatre.auth.email;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private static final String CODE_PREFIX = "email-code:";
    private static final String VERIFIED_PREFIX = "email-verified:";
    private static final String COOLDOWN_PREFIX = "email-cooldown:";
    private static final String ATTEMPT_PREFIX = "email-attempt:";
    private static final String IP_ATTEMPT_PREFIX = "email-send-ip:";
    private static final long CODE_EXPIRATION_MINUTES = 5;
    private static final long VERIFIED_EXPIRATION_MINUTES = 30;
    private static final long CODE_EXPIRATION_SECONDS = CODE_EXPIRATION_MINUTES * 60;
    private static final long COOLDOWN_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final long IP_ATTEMPT_WINDOW_MINUTES = 10;
    private static final int MAX_SENDS_PER_IP = 5;

    // GET과 DEL을 원자적으로 묶어, 동시 요청(더블클릭 등)으로 인한 인증 상태 이중 소비를 막는다.
    // KEYS[1]=verifiedKey / 반환값: 있으면 값을 반환하며 즉시 삭제, 없으면 nil
    private static final String CHECK_AND_CONSUME_VERIFIED_SCRIPT = """
            local value = redis.call('GET', KEYS[1])
            if value then
                redis.call('DEL', KEYS[1])
            end
            return value
            """;
    private static final RedisScript<String> CHECK_AND_CONSUME_VERIFIED_REDIS_SCRIPT = RedisScript
            .of(CHECK_AND_CONSUME_VERIFIED_SCRIPT, String.class);

    private final EmailService emailService;
    private final RedisTemplate<String, String> redisTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    public void admitAttempt(String clientIp) {
        checkIpNotExceeded(clientIp);
    }

    public long issueCode(String email) {
        String cooldownKey = COOLDOWN_PREFIX + email;
        Boolean isOnCooldown = redisTemplate.hasKey(cooldownKey);

        if (Boolean.TRUE.equals(isOnCooldown)) {
            throw new BusinessException(ErrorCode.EMAIL_SEND_COOLDOWN);
        }

        String code = generateCode();
        emailService.sendVerificationCode(email, code);

        String key = CODE_PREFIX + email;
        redisTemplate.opsForValue().set(key, code, Duration.ofMinutes(CODE_EXPIRATION_MINUTES));

        String attemptKey = ATTEMPT_PREFIX + email;
        redisTemplate.delete(attemptKey);

        redisTemplate.opsForValue().set(cooldownKey, "1", Duration.ofSeconds(COOLDOWN_SECONDS));

        return CODE_EXPIRATION_SECONDS;
    }

    private void checkIpNotExceeded(String clientIp) {
        String ipAttemptKey = IP_ATTEMPT_PREFIX + clientIp;
        Long attempts = redisTemplate.opsForValue().increment(ipAttemptKey);
        redisTemplate.expire(ipAttemptKey, Duration.ofMinutes(IP_ATTEMPT_WINDOW_MINUTES));

        if (attempts != null && attempts > MAX_SENDS_PER_IP) {
            throw new BusinessException(ErrorCode.EMAIL_SEND_COOLDOWN);
        }
    }

    public void verifyCode(String email, String inputCode) {
        String key = CODE_PREFIX + email;
        String savedCode = redisTemplate.opsForValue().get(key);

        if (savedCode == null) {
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }

        if (!savedCode.equals(inputCode)) {
            String attemptKey = ATTEMPT_PREFIX + email;
            Long attempts = redisTemplate.opsForValue().increment(attemptKey);
            redisTemplate.expire(attemptKey, Duration.ofMinutes(CODE_EXPIRATION_MINUTES));

            if (attempts != null && attempts >= MAX_ATTEMPTS) {
                redisTemplate.delete(key);
                redisTemplate.delete(attemptKey);
                throw new BusinessException(ErrorCode.TOO_MANY_VERIFICATION_ATTEMPTS);
            }

            throw new BusinessException(ErrorCode.INVALID_VERIFICATION_CODE);
        }

        redisTemplate.delete(key);
        redisTemplate.delete(ATTEMPT_PREFIX + email);

        String verifiedKey = VERIFIED_PREFIX + email;
        redisTemplate.opsForValue().set(verifiedKey, "true", Duration.ofMinutes(VERIFIED_EXPIRATION_MINUTES));
    }

    public void checkVerified(String email) {
        String verifiedKey = VERIFIED_PREFIX + email;
        String verified = redisTemplate.execute(CHECK_AND_CONSUME_VERIFIED_REDIS_SCRIPT, List.of(verifiedKey));

        if (verified == null) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED);
        }
    }

    private String generateCode() {
        int code = 100000 + secureRandom.nextInt(900000);
        return String.valueOf(code);
    }
}