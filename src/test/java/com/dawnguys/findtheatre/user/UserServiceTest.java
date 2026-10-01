package com.dawnguys.findtheatre.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.email.EmailVerificationService;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.dto.DeleteUserRequest;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long USER_ID = 1L;
    private static final String ATTEMPT_KEY = "withdraw:{" + USER_ID + "}:attempt";
    private static final String LOCK_KEY = "withdraw:{" + USER_ID + "}:lock";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private AuthService authService;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @InjectMocks
    private UserService userService;

    // deleteUser()가 내부에서
    // TransactionSynchronizationManager.registerSynchronization()을
    // 호출하는데, 이건 "트랜잭션 동기화가 활성화된 상태"에서만 허용된다. 단위 테스트에는
    // 실제 Spring 트랜잭션이 없으므로, 수동으로 켜고(@BeforeEach) 꺼준다(@AfterEach).
    // 안 해주면 IllegalStateException이 발생한다.
    @BeforeEach
    void setUpTransactionSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDownTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private User localUser() {
        User user = new User("test@example.com", "encodedPassword");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    private User socialUser() {
        User user = new User("social@example.com", null);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    @Test
    void 탈퇴_시_소셜로그인_계정은_비밀번호_확인_없이_바로_삭제된다() {
        // given
        User user = socialUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

        // when
        userService.deleteUser(USER_ID, new DeleteUserRequest(null));

        // then
        verify(userRepository).delete(user);
        // 소셜 계정은 잠금 로직 자체를 타지 않으므로 Redis 체크가 전혀 호출되지 않는다.
        verify(redisTemplate, never()).hasKey(any());
        verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any(), any(), any());
    }

    @Test
    void 탈퇴_시_비밀번호가_틀리면_예외와_함께_실패_횟수가_증가한다() {
        // given
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);
        when(redisTemplate.<Long>execute(any(RedisScript.class), eq(java.util.List.of(ATTEMPT_KEY, LOCK_KEY)),
                any(), any(), any())).thenReturn(2L);

        // when & then
        BusinessException exception = catchThrowableOfType(
                () -> userService.deleteUser(USER_ID, new DeleteUserRequest("wrong")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_CURRENT_PASSWORD);
        assertThat(exception.getExtensions())
                .containsEntry("attemptCount", 2L)
                .containsEntry("maxAttempts", 5)
                .containsEntry("attemptsLeft", 3L);
        verify(userRepository, never()).delete(any());
        verify(authService, never()).logout(USER_ID);
    }

    @Test
    void 탈퇴_5회_연속_실패하면_잠기고_세션이_로그아웃된다() {
        // given
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);
        when(redisTemplate.<Long>execute(any(RedisScript.class), eq(java.util.List.of(ATTEMPT_KEY, LOCK_KEY)),
                any(), any(), any())).thenReturn(5L);

        // when & then
        BusinessException exception = catchThrowableOfType(
                () -> userService.deleteUser(USER_ID, new DeleteUserRequest("wrong")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.WITHDRAWAL_LOCKED);
        assertThat(exception.getExtensions()).containsEntry("retryAfterSeconds", 300L);
        // 탈취된 토큰으로 무차별 대입을 시도했을 가능성에 대비해, 잠기는 순간 세션도 강제 로그아웃해야 한다.
        verify(authService).logout(USER_ID);
        verify(userRepository, never()).delete(any());
    }

    @Test
    void 이미_잠긴_상태면_비밀번호_확인_없이_즉시_거부된다() {
        // given
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(true);
        when(redisTemplate.getExpire(LOCK_KEY)).thenReturn(250L);

        // when & then
        BusinessException exception = catchThrowableOfType(
                () -> userService.deleteUser(USER_ID, new DeleteUserRequest("아무거나")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.WITHDRAWAL_LOCKED);
        assertThat(exception.getExtensions()).containsEntry("retryAfterSeconds", 250L);
        // 이미 잠겨있으면 비밀번호 비교 자체를 시도하지 않아야 한다(불필요한 해시 연산 방지).
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void 탈퇴_시_비밀번호가_맞으면_성공하고_실패_카운터가_초기화된다() {
        // given
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        when(passwordEncoder.matches("correct", "encodedPassword")).thenReturn(true);

        // when
        userService.deleteUser(USER_ID, new DeleteUserRequest("correct"));

        // then
        verify(redisTemplate).delete(ATTEMPT_KEY);
        verify(userRepository).delete(user);
        // 실패 카운터 증가 스크립트는 비밀번호가 틀렸을 때만 호출되어야 한다.
        verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any(), any(), any());
    }

    @Test
    void 존재하지_않는_사용자면_예외가_발생한다() {
        // given
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> userService.deleteUser(USER_ID, new DeleteUserRequest("아무거나")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }
}