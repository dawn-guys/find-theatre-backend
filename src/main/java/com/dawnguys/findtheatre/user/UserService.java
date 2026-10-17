package com.dawnguys.findtheatre.user;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.email.EmailVerificationService;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import com.dawnguys.findtheatre.user.dto.ChangePasswordRequest;
import com.dawnguys.findtheatre.user.dto.DeleteUserRequest;
import com.dawnguys.findtheatre.user.dto.PasswordResetRequest;
import com.dawnguys.findtheatre.user.dto.SignupRequest;
import com.dawnguys.findtheatre.user.dto.UserResponse;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private static final int MAX_WITHDRAW_ATTEMPTS = 5;
    private static final long WITHDRAW_ATTEMPT_WINDOW_MINUTES = 5;
    private static final long WITHDRAW_LOCK_MINUTES = 5;

    // 잠금 확인 + 시도 횟수 증가를 비밀번호 비교 전에 원자적으로 처리해 동시요청 레이스 컨디션을 막는다.
    // KEYS[1]=lockKey, KEYS[2]=attemptKey / ARGV[1]=attempt TTL(초), ARGV[2]=최대 시도,
    // ARGV[3]=잠금 TTL(초)
    // 반환값: 이미 잠김=-1, 아니면 누적 시도 횟수
    private static final String WITHDRAW_ADMIT_SCRIPT = """
            if redis.call('EXISTS', KEYS[1]) == 1 then
                return -1
            end
            local attempts = redis.call('INCR', KEYS[2])
            redis.call('EXPIRE', KEYS[2], ARGV[1])
            if attempts >= tonumber(ARGV[2]) then
                redis.call('SET', KEYS[1], '1', 'EX', ARGV[3])
                redis.call('DEL', KEYS[2])
            end
            return attempts
            """;
    private static final RedisScript<Long> WITHDRAW_ADMIT_REDIS_SCRIPT = RedisScript.of(WITHDRAW_ADMIT_SCRIPT,
            Long.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService emailVerificationService;
    private final AuthService authService;
    private final RedisTemplate<String, String> redisTemplate;

    private static String attemptKey(Long userId) {
        return "withdraw:{" + userId + "}:attempt";
    }

    private static String lockKey(Long userId) {
        return "withdraw:{" + userId + "}:lock";
    }

    @Transactional
    public UserResponse signup(SignupRequest request) {
        String email = EmailNormalizer.normalize(request.email());

        // 사용자 열거 공격 방지: 중복 체크보다 이메일 소유권(인증) 확인을 먼저 한다.
        emailVerificationService.checkVerified(email);

        if (userRepository.findByEmail(email).isPresent()) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        String encodedPassword = passwordEncoder.encode(request.password());
        User user = new User(email, encodedPassword);

        try {
            User savedUser = userRepository.save(user);
            return UserResponse.from(savedUser);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(Long id) {
        User user = findUserById(id);
        return UserResponse.from(user);
    }

    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        try {
            return userRepository.findByEmail(EmailNormalizer.normalize(email)).isPresent();
        } catch (DataAccessException e) {
            // 이 체크는 UX 보조용 정보일 뿐 핵심 검증이 아니다 - 실패해도 false로 안전하게 처리.
            // 실제 중복 차단은 signup()/resetPassword()에서 DB 유니크 제약으로 최종 보장된다.
            log.warn("이메일 존재 여부 확인 중 DB 조회 실패, false로 처리", e);
            return false;
        }
    }

    // 비밀번호 재설정 메일은 비밀번호가 있는 계정(LOCAL)에만 보낸다.
    // 소셜 계정은 재설정 단계에서 NO_PASSWORD_SET으로 막히므로, 발송 단계에서 미리 거른다.
    @Transactional(readOnly = true)
    public boolean hasPassword(String email) {
        try {
            return userRepository.findByEmail(EmailNormalizer.normalize(email))
                    .map(user -> user.getPassword() != null)
                    .orElse(false);
        } catch (DataAccessException e) {
            log.warn("비밀번호 보유 여부 확인 중 DB 조회 실패, false로 처리", e);
            return false;
        }
    }

    @Transactional
    public UserResponse changePassword(Long id, ChangePasswordRequest request) {
        User user = findUserById(id);

        if (user.getPassword() == null) {
            throw new BusinessException(ErrorCode.NO_PASSWORD_SET);
        }

        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new BusinessException(ErrorCode.SAME_AS_OLD_PASSWORD);
        }

        user.changePassword(passwordEncoder.encode(request.newPassword()));

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                authService.logout(id);
                resetWithdrawalLockState(id);
            }
        });

        return UserResponse.from(user);
    }

    @Transactional
    public void resetPassword(PasswordResetRequest request) {
        String email = EmailNormalizer.normalize(request.email());

        emailVerificationService.checkVerified(email);

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (user.getPassword() == null) {
            throw new BusinessException(ErrorCode.NO_PASSWORD_SET);
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new BusinessException(ErrorCode.SAME_AS_OLD_PASSWORD);
        }

        user.changePassword(passwordEncoder.encode(request.newPassword()));

        Long userId = user.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                authService.logout(userId);
                resetWithdrawalLockState(userId);
            }
        });
    }

    @Transactional
    public void deleteUser(Long id, DeleteUserRequest request) {
        User user = findUserById(id);

        if (user.getPassword() != null) {
            long attempts = admitWithdrawalAttempt(id);

            boolean passwordCorrect = request.password() != null
                    && passwordEncoder.matches(request.password(), user.getPassword());

            if (!passwordCorrect) {
                if (attempts >= MAX_WITHDRAW_ATTEMPTS) {
                    log.warn("회원 탈퇴 비밀번호 확인 {}회 연속 실패로 계정 잠금: userId={}", MAX_WITHDRAW_ATTEMPTS, id);
                    authService.logout(id);
                    throw new BusinessException(ErrorCode.WITHDRAWAL_LOCKED,
                            Map.of("retryAfterSeconds", WITHDRAW_LOCK_MINUTES * 60));
                }

                long attemptsLeft = Math.max(MAX_WITHDRAW_ATTEMPTS - attempts, 0);
                throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD, Map.of(
                        "attemptCount", attempts,
                        "maxAttempts", MAX_WITHDRAW_ATTEMPTS,
                        "attemptsLeft", attemptsLeft));
            }

            clearWithdrawFailures(id);
        } else {
            // 소셜 로그인 계정(비밀번호 없음)은 이메일 인증으로 본인확인을 대체한다.
            // 탈퇴 전 프론트가 /api/email/send + /api/email/verify를 먼저 거쳐야 한다.
            emailVerificationService.checkVerified(user.getEmail());
        }

        userRepository.delete(user);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                authService.logout(id);
            }
        });
    }

    // 임계치에 도달해도 여기서 거부하지 않는다 - 비밀번호 비교 결과까지 보고 deleteUser()에서 최종 판단한다.
    private long admitWithdrawalAttempt(Long userId) {
        String attemptKey = attemptKey(userId);
        String lockKey = lockKey(userId);

        Long attempts;
        try {
            attempts = redisTemplate.execute(WITHDRAW_ADMIT_REDIS_SCRIPT,
                    List.of(lockKey, attemptKey),
                    String.valueOf(WITHDRAW_ATTEMPT_WINDOW_MINUTES * 60),
                    String.valueOf(MAX_WITHDRAW_ATTEMPTS),
                    String.valueOf(WITHDRAW_LOCK_MINUTES * 60));
        } catch (DataAccessException e) {
            log.error("Redis 장애로 탈퇴 시도 허용 여부를 판정하지 못해 건너뜀: userId={}", userId, e);
            return 0L;
        }

        if (attempts == null) {
            return 0L;
        }

        if (attempts == -1L) {
            Long remainingSeconds = redisTemplate.getExpire(lockKey);
            throw new BusinessException(ErrorCode.WITHDRAWAL_LOCKED, Map.of(
                    "retryAfterSeconds", remainingSeconds == null || remainingSeconds < 0
                            ? WITHDRAW_LOCK_MINUTES * 60
                            : remainingSeconds));
        }

        return attempts;
    }

    private void clearWithdrawFailures(Long userId) {
        try {
            redisTemplate.delete(List.of(attemptKey(userId), lockKey(userId)));
        } catch (DataAccessException e) {
            log.warn("Redis 장애로 탈퇴 실패 카운터 정리를 건너뜀: userId={}", userId, e);
        }
    }

    private void resetWithdrawalLockState(Long userId) {
        try {
            redisTemplate.delete(attemptKey(userId));
            redisTemplate.delete(lockKey(userId));
        } catch (DataAccessException e) {
            log.warn("Redis 장애로 탈퇴 잠금 상태 초기화를 건너뜀: userId={}", userId, e);
        }
    }

    private User findUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }
}