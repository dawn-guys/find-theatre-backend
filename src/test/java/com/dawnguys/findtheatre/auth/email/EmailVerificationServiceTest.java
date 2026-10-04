package com.dawnguys.findtheatre.auth.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    private static final String EMAIL = "test@example.com";
    private static final String CLIENT_IP = "127.0.0.1";

    @Mock
    private EmailService emailService;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private EmailVerificationService emailVerificationService;

    @SuppressWarnings("unchecked")
    private void stubCheckVerifiedScript(String returnValue) {
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("email-verified:" + EMAIL))))
                .thenReturn(returnValue);
    }

    // ---------- admitAttempt ----------

    @Test
    void IP별_발송시도가_5회_이하면_통과한다() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment("email-send-ip:" + CLIENT_IP)).thenReturn(5L);

        emailVerificationService.admitAttempt(CLIENT_IP);

        verify(redisTemplate).expire(eq("email-send-ip:" + CLIENT_IP), eq(Duration.ofMinutes(10)));
    }

    @Test
    void IP별_발송시도가_5회를_초과하면_거부된다() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment("email-send-ip:" + CLIENT_IP)).thenReturn(6L);

        BusinessException exception = catchThrowableOfType(
                () -> emailVerificationService.admitAttempt(CLIENT_IP), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_COOLDOWN);
    }

    // ---------- issueCode ----------

    @Test
    void 쿨다운_중이면_발송이_거부된다() {
        when(redisTemplate.hasKey("email-cooldown:" + EMAIL)).thenReturn(true);

        BusinessException exception = catchThrowableOfType(
                () -> emailVerificationService.issueCode(EMAIL), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_COOLDOWN);
        verify(emailService, never()).sendVerificationCode(anyString(), anyString());
    }

    @Test
    void 쿨다운이_아니면_코드를_발송하고_만료시간을_반환한다() {
        when(redisTemplate.hasKey("email-cooldown:" + EMAIL)).thenReturn(false);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        long expirationSeconds = emailVerificationService.issueCode(EMAIL);

        assertThat(expirationSeconds).isEqualTo(300L);
        verify(emailService).sendVerificationCode(eq(EMAIL), anyString());
        verify(valueOperations).set(eq("email-code:" + EMAIL), anyString(), eq(Duration.ofMinutes(5)));
        verify(valueOperations).set(eq("email-cooldown:" + EMAIL), eq("1"), eq(Duration.ofSeconds(60)));
    }

    // ---------- verifyCode ----------

    @Test
    void 저장된_코드가_없으면_만료로_처리된다() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("email-code:" + EMAIL)).thenReturn(null);

        BusinessException exception = catchThrowableOfType(
                () -> emailVerificationService.verifyCode(EMAIL, "123456"), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VERIFICATION_CODE_EXPIRED);
    }

    @Test
    void 코드가_일치하면_인증완료_상태로_저장된다() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("email-code:" + EMAIL)).thenReturn("123456");

        emailVerificationService.verifyCode(EMAIL, "123456");

        verify(valueOperations).set(eq("email-verified:" + EMAIL), eq("true"), eq(Duration.ofMinutes(30)));
        verify(redisTemplate).delete("email-code:" + EMAIL);
    }

    @Test
    void 코드가_틀리면_시도횟수가_증가하고_거부된다() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("email-code:" + EMAIL)).thenReturn("123456");
        when(valueOperations.increment("email-attempt:" + EMAIL)).thenReturn(1L);

        BusinessException exception = catchThrowableOfType(
                () -> emailVerificationService.verifyCode(EMAIL, "wrong"), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_VERIFICATION_CODE);
    }

    @Test
    void 코드_시도가_5회째_틀리면_코드가_삭제되고_차단된다() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("email-code:" + EMAIL)).thenReturn("123456");
        when(valueOperations.increment("email-attempt:" + EMAIL)).thenReturn(5L);

        BusinessException exception = catchThrowableOfType(
                () -> emailVerificationService.verifyCode(EMAIL, "wrong"), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_VERIFICATION_ATTEMPTS);
        verify(redisTemplate).delete("email-code:" + EMAIL);
        verify(redisTemplate).delete("email-attempt:" + EMAIL);
    }

    // ---------- checkVerified ----------

    @Test
    void 인증완료_상태면_통과하고_상태가_원자적으로_소비된다() {
        stubCheckVerifiedScript("true");

        emailVerificationService.checkVerified(EMAIL);

        verify(redisTemplate).execute(any(RedisScript.class), eq(List.of("email-verified:" + EMAIL)));
    }

    @Test
    void 인증완료_상태가_아니면_거부된다() {
        stubCheckVerifiedScript(null);

        BusinessException exception = catchThrowableOfType(
                () -> emailVerificationService.checkVerified(EMAIL), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED);
    }
}