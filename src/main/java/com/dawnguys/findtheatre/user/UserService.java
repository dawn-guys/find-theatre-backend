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

    // 보안: "잠금 여부 확인(읽기) -> 비밀번호 비교 -> 실패 시 기록(쓰기)" 순서로 나누면,
    // 동시에 여러 요청이 들어왔을 때 전부 "아직 안 잠김" 상태로 잠금 확인을 통과한 뒤
    // 각자 비밀번호 비교를 진행해버린다. 그중 하나가 늦게 실패를 기록해 잠금이 걸려도,
    // 이미 비교 중이던 나머지 요청은 멈추지 않고 끝까지 진행된다 - 동시 요청 개수만큼
    // 최대 시도 횟수 제한을 우회할 수 있는 레이스 컨디션이다.
    //
    // 이를 막기 위해 "잠금 확인 + 시도횟수 증가 + 임계치 판정"을 비밀번호 비교보다
    // *먼저*, 하나의 Redis 스크립트로 원자적으로 처리한다. Redis는 스크립트 실행을
    // 직렬화하므로, 동시에 몇 개가 들어와도 한 윈도우당 정확히 N개까지만 이 관문을
    // 통과해 비밀번호 비교 단계에 도달할 수 있다.
    //
    // 주의: 임계치에 도달했다고 해서 이 스크립트/메서드 단계에서 바로 거부하지는 않는다.
    // 원자적 INCR 덕분에 동시 요청 중 정확히 임계치 값을 받는 요청은 단 하나뿐이므로,
    // "그 요청의 비밀번호가 실제로 맞을 가능성"을 끝까지 확인해줘야 한다 (아래 deleteUser 참고).
    //
    // KEYS[1]=lockKey, KEYS[2]=attemptKey
    // ARGV[1]=시도 카운터 TTL(초), ARGV[2]=최대 시도 횟수, ARGV[3]=잠금 TTL(초)
    // 반환값: 이미 잠겨 있으면 -1, 아니면 이번 시도를 포함한 누적 시도 횟수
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
            // 보안: 잠금 여부 확인 + 시도횟수 증가를 비밀번호 비교보다 먼저, 원자적으로 수행한다.
            // 이미 잠겨 있다면 여기서 바로 예외가 던져지고 비밀번호 비교 자체가 실행되지 않는다.
            // (단, 이번 시도로 "방금" 임계치에 막 도달한 경우에는 여기서 거부하지 않는다 -
            // 이 요청의 비밀번호가 맞을 수도 있으므로, 최종 판단은 비밀번호 비교 이후로 미룬다.)
            long attempts = admitWithdrawalAttempt(id);

            boolean passwordCorrect = request.password() != null
                    && passwordEncoder.matches(request.password(), user.getPassword());

            if (!passwordCorrect) {
                // 이번 시도가 임계치에 도달한 시도였고, 게다가 비밀번호까지 틀렸다면
                // 그제서야 잠그고 강제 로그아웃한다. (lock 자체는 스크립트가 이미 걸어둔 상태)
                if (attempts >= MAX_WITHDRAW_ATTEMPTS) {
                    log.warn("회원 탈퇴 비밀번호 확인 {}회 연속 실패로 계정 잠금: userId={}", MAX_WITHDRAW_ATTEMPTS, id);
                    // 탈취된 토큰으로 무차별 대입을 시도했을 가능성을 대비해, 잠금과 동시에
                    // 현재 발급된 토큰도 전부 무효화해 재로그인을 강제한다.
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

            // 비밀번호가 맞았다면, 설령 이번 시도가 임계치를 막 넘겨 스크립트가 선제적으로
            // lock을 걸어뒀더라도 정당한 본인 확인이 끝난 것이므로 attempt/lock을 모두 지운다.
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

    // 잠금 여부 확인 + 시도횟수 증가를 원자적으로 수행한다.
    // 이미 잠겨 있으면 예외를 던진다. 아니라면 이번 시도를 포함한 누적 시도 횟수를 반환하며,
    // 이 값이 임계치 이상이어도 여기서는 거부하지 않는다 - 그 판단은 호출부(deleteUser)에서
    // 비밀번호 비교 결과까지 본 뒤에 내린다.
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
            // Redis 장애로 판정할 수 없는 경우, 브루트포스 방어 기능 하나 때문에
            // 회원 탈퇴(개인정보 삭제 요청권 등 법적으로 보장돼야 하는 기능)가
            // 통째로 막히면 안 되므로 fail-open 한다 - 통과시킨다.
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

    // 성공 시 attempt 카운터뿐 아니라 lock도 함께 지운다.
    // (이 시도 자체가 임계치를 넘겨 스크립트가 선제적으로 lock을 걸었을 수 있기 때문)
    private void clearWithdrawFailures(Long userId) {
        try {
            redisTemplate.delete(List.of(attemptKey(userId), lockKey(userId)));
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