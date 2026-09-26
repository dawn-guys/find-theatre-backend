package com.dawnguys.findtheatre.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String TEST_IP = "127.0.0.1";

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private AuthService authService;

    @Test
    void 로그인_성공하면_토큰이_발급된다() {
        // given
        User user = new User("test@example.com", "encodedPassword");
        ReflectionTestUtils.setField(user, "id", 1L);

        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("1234", "encodedPassword")).thenReturn(true);
        when(jwtTokenProvider.createAccessToken(1L)).thenReturn("access-token");
        when(jwtTokenProvider.createRefreshToken(1L)).thenReturn("refresh-token");
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ReflectionTestUtils.setField(authService, "refreshTokenExpiration", 1209600000L);

        // when
        TokenResponse response = authService.login(new LoginRequest("test@example.com", "1234"), TEST_IP);

        // then
        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.refreshToken()).isEqualTo("refresh-token");
    }

    @Test
    void 비밀번호가_틀리면_예외가_발생한다() {
        // given
        User user = new User("test@example.com", "encodedPassword");
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);
        // 비밀번호 실패 시 Redis에 실패 횟수를 기록하므로 opsForValue()가 필요하다.
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        // when & then
        assertThatThrownBy(() -> authService.login(new LoginRequest("test@example.com", "wrong"), TEST_IP))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 존재하지_않는_이메일도_비밀번호_실패와_동일하게_처리된다() {
        // given
        // 이메일 자체가 없는 경우와 비밀번호만 틀린 경우가 다르게 처리되면
        // (예: 실패 횟수를 세지 않는 등) 응답 차이로 가입 여부가 노출될 수 있다.
        // 이 테스트는 두 경우가 동일한 예외를 던지는지 확인한다.
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        // when & then
        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "1234"), TEST_IP))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void 잠긴_계정은_비밀번호가_맞아도_로그인이_거부된다() {
        // given
        when(redisTemplate.hasKey("login-lock:ip:test@example.com:" + TEST_IP)).thenReturn(true);

        // when & then
        assertThatThrownBy(() -> authService.login(new LoginRequest("test@example.com", "1234"), TEST_IP))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.LOGIN_LOCKED);
    }
}