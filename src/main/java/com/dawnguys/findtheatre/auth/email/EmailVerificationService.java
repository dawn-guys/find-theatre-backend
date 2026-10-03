package com.dawnguys.findtheatre.auth.email;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import java.security.SecureRandom;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private static final String CODE_PREFIX = "email-code:";
    private static final String VERIFIED_PREFIX = "email-verified:";
    private static final String COOLDOWN_PREFIX = "email-cooldown:";
    private static final String ATTEMPT_PREFIX = "email-attempt:";
    // 같은 IP에서 짧은 시간에 서로 다른 이메일로 계속 발송 요청하는 것을 막는다.
    // "이메일별" 쿨다운만으로는 이메일 주소를 바꿔가며 요청하는 걸 막을 수 없다.
    private static final String IP_ATTEMPT_PREFIX = "email-send-ip:";
    private static final long CODE_EXPIRATION_MINUTES = 5;
    private static final long VERIFIED_EXPIRATION_MINUTES = 30;
    private static final long CODE_EXPIRATION_SECONDS = CODE_EXPIRATION_MINUTES * 60;
    private static final long COOLDOWN_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final long IP_ATTEMPT_WINDOW_MINUTES = 10;
    private static final int MAX_SENDS_PER_IP = 5;

    private final EmailService emailService;
    private final RedisTemplate<String, String> redisTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    // 메일을 실제로 보내든 안 보내든(중복이라 생략하든) 호출 시점에 한 번은 반드시 거쳐야 한다.
    // IP 제한을 여기로 분리해서, "체크만 하고 메일은 생략하는" 경로도 같은 제한을 받게 한다.
    public void admitAttempt(String clientIp) {
        checkIpNotExceeded(clientIp);
    }

    // IP 체크는 호출부(admitAttempt)에서 이미 끝났다고 보고, 이메일 쿨다운 체크 + 실제 발송만 담당.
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

    // 같은 IP가 10분 안에 5번 넘게 발송을 시도하면(이메일 주소를 바꿔가며 요청해도)
    // 더 이상 보내지 않는다. 실제 메일 발송한도 소진, 제3자 스팸 신고를 막기 위함.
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
        String verified = redisTemplate.opsForValue().get(verifiedKey);

        if (verified == null) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED);
        }

        redisTemplate.delete(verifiedKey);
    }

    private String generateCode() {
        int code = 100000 + secureRandom.nextInt(900000);
        return String.valueOf(code);
    }
}