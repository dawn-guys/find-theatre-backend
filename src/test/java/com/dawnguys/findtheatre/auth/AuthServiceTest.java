package com.dawnguys.findtheatre.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.AuthProvider;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    private static final Long USER_ID = 1L;
    private static final String EMAIL = "test@example.com";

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

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ReflectionTestUtils.setField(authService, "refreshTokenExpiration", 3_600_000L);
    }

    private User localUser() {
        User user = new User(EMAIL, "encodedPassword");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    private User socialUser() {
        User user = new User(EMAIL, AuthProvider.GOOGLE, "google-1");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    // ---------- login ----------

    @Test
    void 로그인_성공하면_토큰이_발급된다() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(localUser()));
        when(passwordEncoder.matches("password1", "encodedPassword")).thenReturn(true);
        when(jwtTokenProvider.createAccessToken(USER_ID)).thenReturn("access");
        when(jwtTokenProvider.createRefreshToken(USER_ID)).thenReturn("refresh");

        TokenResponse response = authService.login(new LoginRequest(EMAIL, "password1"), "1.2.3.4");

        assertThat(response.accessToken()).isEqualTo("access");
        verify(valueOperations).set(eq("refresh:" + USER_ID), eq("refresh"), any(Duration.class));
    }

    @Test
    void 로그인_존재하지_않는_이메일이면_더미해시로_비교후_실패한다() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        BusinessException exception = catchThrowableOfType(
                () -> authService.login(new LoginRequest(EMAIL, "whatever"), "1.2.3.4"),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        // 보안: 계정이 없어도 더미 해시와 비교해 타이밍 차이로 계정 존재 여부가 드러나지 않게 한다.
        verify(passwordEncoder).matches(eq("whatever"), anyString());
        verify(userRepository, never()).findByEmail(eq(EMAIL + "x"));
    }

    @Test
    void 로그인_소셜전용_계정이면_더미해시로_비교후_실패한다() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(socialUser()));

        BusinessException exception = catchThrowableOfType(
                () -> authService.login(new LoginRequest(EMAIL, "whatever"), "1.2.3.4"),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        verify(passwordEncoder).matches(eq("whatever"), anyString());
    }

    @Test
    void 로그인_비밀번호가_틀리면_실패한다() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(localUser()));
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);

        BusinessException exception = catchThrowableOfType(
                () -> authService.login(new LoginRequest(EMAIL, "wrong"), "1.2.3.4"),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void 로그인_IP_잠금상태면_비밀번호_확인없이_거부된다() {
        when(redisTemplate.hasKey(contains("login-lock:ip:"))).thenReturn(true);

        BusinessException exception = catchThrowableOfType(
                () -> authService.login(new LoginRequest(EMAIL, "whatever"), "1.2.3.4"),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.LOGIN_LOCKED);
        verify(userRepository, never()).findByEmail(anyString());
    }

    @Test
    void 로그인_연속실패_IP_최대횟수_도달하면_IP가_잠긴다() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(localUser()));
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);
        when(valueOperations.increment(contains("ip:"))).thenReturn(5L);
        when(valueOperations.increment(contains("email:"))).thenReturn(1L);

        catchThrowableOfType(() -> authService.login(new LoginRequest(EMAIL, "wrong"), "1.2.3.4"),
                BusinessException.class);

        verify(valueOperations).set(contains("login-lock:ip:"), eq("1"), eq(Duration.ofMinutes(5)));
    }

    // ---------- issueOAuthCode / exchangeOAuthCode ----------

    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    // RFC 7636 부록 B의 예시 쌍
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    @Test
    void OAuth_코드_발급시_challenge가_code에_묶여_저장된다() {
        String code = authService.issueOAuthCode(USER_ID, CHALLENGE);

        assertThat(code).isNotBlank();
        verify(valueOperations).set(eq("oauth-code:" + code), eq(USER_ID + ":" + CHALLENGE),
                eq(Duration.ofSeconds(60)));
    }

    @Test
    void OAuth_코드교환_verifier_해시가_challenge와_일치하면_토큰이_발급된다() {
        when(valueOperations.getAndDelete("oauth-code:abc")).thenReturn(USER_ID + ":" + CHALLENGE);
        when(jwtTokenProvider.createAccessToken(USER_ID)).thenReturn("access");
        when(jwtTokenProvider.createRefreshToken(USER_ID)).thenReturn("refresh");

        TokenResponse response = authService.exchangeOAuthCode("abc", VERIFIER);

        assertThat(response.accessToken()).isEqualTo("access");
    }

    @Test
    void S256_변환은_RFC7636_예시와_일치한다() {
        assertThat(AuthService.toCodeChallenge(VERIFIER)).isEqualTo(CHALLENGE);
    }

    @Test
    void OAuth_코드교환_verifier가_틀리면_거부된다() {
        when(valueOperations.getAndDelete("oauth-code:abc")).thenReturn(USER_ID + ":" + CHALLENGE);

        BusinessException exception = catchThrowableOfType(
                () -> authService.exchangeOAuthCode("abc", "wrong-verifier"),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    @Test
    void OAuth_코드교환_verifier가_없으면_거부된다() {
        when(valueOperations.getAndDelete("oauth-code:abc")).thenReturn(USER_ID + ":" + CHALLENGE);

        BusinessException exception = catchThrowableOfType(
                () -> authService.exchangeOAuthCode("abc", null),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    @Test
    void OAuth_코드교환_만료되었거나_이미_사용된_코드면_거부된다() {
        when(valueOperations.getAndDelete("oauth-code:expired")).thenReturn(null);

        BusinessException exception = catchThrowableOfType(
                () -> authService.exchangeOAuthCode("expired", VERIFIER),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    // ---------- refresh / logout ----------

    @Test
    void 토큰_재발급_유효한_리프레시토큰이면_성공한다() {
        when(jwtTokenProvider.validateToken("refresh-token")).thenReturn(true);
        when(jwtTokenProvider.isAccessToken("refresh-token")).thenReturn(false);
        when(jwtTokenProvider.getUserId("refresh-token")).thenReturn(USER_ID);
        when(valueOperations.get("refresh:" + USER_ID)).thenReturn("refresh-token");
        when(jwtTokenProvider.createAccessToken(USER_ID)).thenReturn("new-access");
        when(jwtTokenProvider.createRefreshToken(USER_ID)).thenReturn("new-refresh");

        TokenResponse response = authService.refresh(new RefreshTokenRequest("refresh-token"));

        assertThat(response.accessToken()).isEqualTo("new-access");
    }

    @Test
    void 토큰_재발급_저장된_토큰과_다르면_거부된다() {
        when(jwtTokenProvider.validateToken("refresh-token")).thenReturn(true);
        when(jwtTokenProvider.isAccessToken("refresh-token")).thenReturn(false);
        when(jwtTokenProvider.getUserId("refresh-token")).thenReturn(USER_ID);
        when(valueOperations.get("refresh:" + USER_ID)).thenReturn("different-token");

        BusinessException exception = catchThrowableOfType(
                () -> authService.refresh(new RefreshTokenRequest("refresh-token")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    @Test
    void 로그아웃하면_리프레시토큰이_삭제된다() {
        authService.logout(USER_ID);

        verify(redisTemplate).delete("refresh:" + USER_ID);
    }
}