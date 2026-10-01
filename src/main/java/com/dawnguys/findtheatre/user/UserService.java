package com.dawnguys.findtheatre.user;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.email.EmailVerificationService;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.dto.ChangePasswordRequest;
import com.dawnguys.findtheatre.user.dto.DeleteUserRequest;
import com.dawnguys.findtheatre.user.dto.PasswordResetRequest;
import com.dawnguys.findtheatre.user.dto.SignupRequest;
import com.dawnguys.findtheatre.user.dto.UserResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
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

        // 탈퇴는 이미 JWT로 신원이 확정된 사용자가 수행하는 동작이라, 로그인(IP+이메일 이중 체크)과
        // 달리 userId 하나만 기준으로 잠그면 된다.
        private static final int MAX_WITHDRAW_ATTEMPTS = 5;
        private static final long WITHDRAW_ATTEMPT_WINDOW_MINUTES = 5;
        private static final long WITHDRAW_LOCK_MINUTES = 5;

        // INCR + 임계치 판정 + 잠금(SET)을 하나의 Redis 스크립트로 원자적으로 처리한다.
        // 분리된 호출(hasKey 확인 -> increment -> set)로 하면, 동시 요청이 몰릴 때
        // 실제 시도 횟수가 MAX_WITHDRAW_ATTEMPTS를 넘어선 뒤에야 잠금이 걸리는
        // 레이스 컨디션이 생길 수 있어, 이를 막기 위해 스크립트로 묶는다.
        // KEYS[1]=attemptKey, KEYS[2]=lockKey / ARGV[1]=시도 카운터 TTL(초),
        // ARGV[2]=최대 시도 횟수, ARGV[3]=잠금 TTL(초)
        private static final String WITHDRAW_FAILURE_SCRIPT = """
                        local attempts = redis.call('INCR', KEYS[1])
                        redis.call('EXPIRE', KEYS[1], ARGV[1])
                        if attempts >= tonumber(ARGV[2]) then
                            redis.call('SET', KEYS[2], '1', 'EX', ARGV[3])
                            redis.call('DEL', KEYS[1])
                        end
                        return attempts
                        """;
        private static final RedisScript<Long> WITHDRAW_FAILURE_REDIS_SCRIPT = RedisScript.of(WITHDRAW_FAILURE_SCRIPT,
                        Long.class);

        private final UserRepository userRepository;
        private final PasswordEncoder passwordEncoder;
        private final EmailVerificationService emailVerificationService;
        private final AuthService authService;
        private final RedisTemplate<String, String> redisTemplate;

        // 같은 유저의 attempt/lock 키를 "{userId}" 해시 태그로 묶는다. 지금은 단일 Redis
        // 인스턴스라 의미 없지만, 나중에 Redis Cluster로 바뀌어도 두 키가 항상 같은 슬롯에
        // 배정되게 해서 Lua 스크립트가 CROSSSLOT 에러 없이 계속 동작하게 한다.
        private static String attemptKey(Long userId) {
                return "withdraw:{" + userId + "}:attempt";
        }

        private static String lockKey(Long userId) {
                return "withdraw:{" + userId + "}:lock";
        }

        @Transactional
        public UserResponse signup(SignupRequest request) {
                if (userRepository.findByEmail(request.email()).isPresent()) {
                        throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
                }

                emailVerificationService.checkVerified(request.email());

                String encodedPassword = passwordEncoder.encode(request.password());
                User user = new User(request.email(), encodedPassword);
                User savedUser = userRepository.save(user);

                return UserResponse.from(savedUser);
        }

        @Transactional(readOnly = true)
        public UserResponse getUser(Long id) {
                User user = findUserById(id);
                return UserResponse.from(user);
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
                                // 현재 비밀번호를 알고 있다는 걸 이미 증명했으므로, 과거에 쌓인
                                // 탈퇴 비밀번호 실패 횟수/잠금은 더 이상 의미가 없어 같이 초기화한다.
                                resetWithdrawalLockState(id);
                        }
                });

                return UserResponse.from(user);
        }

        @Transactional
        public void resetPassword(PasswordResetRequest request) {
                emailVerificationService.checkVerified(request.email());

                User user = userRepository.findByEmail(request.email())
                                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

                // 비밀번호 찾기/변경은 일반(LOCAL) 회원가입 계정만 지원한다.
                // 소셜 로그인 계정은 비밀번호 자체를 갖지 않으며, 소셜 로그인으로만 이용한다.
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
                                // 이메일 인증이라는 더 강한 신원 증명을 거쳤으므로, 탈퇴 비밀번호
                                // 실패 횟수/잠금 상태는 의미가 없어져 같이 초기화한다.
                                resetWithdrawalLockState(userId);
                        }
                });
        }

        @Transactional
        public void deleteUser(Long id, DeleteUserRequest request) {
                User user = findUserById(id);

                // 소셜 로그인 전용 계정은 비밀번호가 없어 확인할 방법이 없다.
                // 이미 JWT 인증을 통과한 상태이므로, 비밀번호가 있는 계정만 추가로 비밀번호 확인 및
                // 실패 횟수 제한을 적용한다.
                if (user.getPassword() != null) {
                        assertWithdrawalNotLocked(id);

                        if (request.password() == null
                                        || !passwordEncoder.matches(request.password(), user.getPassword())) {
                                handleWithdrawalFailure(id);
                        }

                        clearWithdrawFailures(id);
                }

                userRepository.delete(user);

                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                                authService.logout(id);
                        }
                });
        }

        private void assertWithdrawalNotLocked(Long userId) {
                String lockKey = lockKey(userId);
                try {
                        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockKey))) {
                                Long remainingSeconds = redisTemplate.getExpire(lockKey);
                                throw new BusinessException(ErrorCode.WITHDRAWAL_LOCKED, Map.of(
                                                "retryAfterSeconds", remainingSeconds == null || remainingSeconds < 0
                                                                ? WITHDRAW_LOCK_MINUTES * 60
                                                                : remainingSeconds));
                        }
                } catch (DataAccessException e) {
                        // Redis 장애로 잠금 여부를 확인할 수 없는 경우, 브루트포스 방어 기능 하나
                        // 때문에 회원 탈퇴(개인정보 삭제 요청권 등 법적으로 보장돼야 하는 기능)가
                        // 통째로 막히면 안 되므로 fail-open 한다 - 잠금 체크를 건너뛰고 진행한다.
                        log.error("Redis 장애로 탈퇴 잠금 상태를 확인하지 못해 건너뜀: userId={}", userId, e);
                }
        }

        // 실패를 기록하고, 최대 횟수에 도달하면 잠그면서(+세션 강제 로그아웃) 예외를 던진다.
        // 도달하지 않았으면 남은 횟수 정보를 담아 예외를 던진다.
        private void handleWithdrawalFailure(Long userId) {
                String attemptKey = attemptKey(userId);
                String lockKey = lockKey(userId);

                Long attempts;
                try {
                        attempts = redisTemplate.execute(WITHDRAW_FAILURE_REDIS_SCRIPT,
                                        List.of(attemptKey, lockKey),
                                        String.valueOf(WITHDRAW_ATTEMPT_WINDOW_MINUTES * 60),
                                        String.valueOf(MAX_WITHDRAW_ATTEMPTS),
                                        String.valueOf(WITHDRAW_LOCK_MINUTES * 60));
                } catch (DataAccessException e) {
                        // Redis 장애로 시도 횟수를 기록/판정할 수 없는 경우, 잠금 기능 없이
                        // "비밀번호가 틀렸다"는 결과만 알려준다. 브루트포스 방어를 일시적으로
                        // 못 하게 되더라도, 탈퇴 기능 자체가 막히는 것보다는 낫다.
                        log.error("Redis 장애로 탈퇴 실패 횟수를 기록하지 못함: userId={}", userId, e);
                        throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
                }

                long attemptCount = (attempts == null) ? MAX_WITHDRAW_ATTEMPTS : attempts;

                if (attemptCount >= MAX_WITHDRAW_ATTEMPTS) {
                        log.warn("회원 탈퇴 비밀번호 확인 {}회 연속 실패로 계정 잠금: userId={}", MAX_WITHDRAW_ATTEMPTS, userId);
                        // 탈취된 토큰으로 무차별 대입을 시도했을 가능성을 대비해, 잠금과 동시에
                        // 현재 발급된 토큰도 전부 무효화해 재로그인을 강제한다.
                        authService.logout(userId);

                        throw new BusinessException(ErrorCode.WITHDRAWAL_LOCKED,
                                        Map.of("retryAfterSeconds", WITHDRAW_LOCK_MINUTES * 60));
                }

                long attemptsLeft = MAX_WITHDRAW_ATTEMPTS - attemptCount;
                throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD, Map.of(
                                "attemptCount", attemptCount,
                                "maxAttempts", MAX_WITHDRAW_ATTEMPTS,
                                "attemptsLeft", attemptsLeft));
        }

        private void clearWithdrawFailures(Long userId) {
                try {
                        redisTemplate.delete(attemptKey(userId));
                } catch (DataAccessException e) {
                        // 카운터 정리 실패는 치명적이지 않다(다음 로그인 때 TTL로 자연 만료됨) -
                        // 탈퇴 자체(이미 비밀번호 확인까지 끝난 상태)를 막을 이유가 없으므로 넘어간다.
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