package com.dawnguys.findtheatre.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.email.EmailVerificationService;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.dto.ChangePasswordRequest;
import com.dawnguys.findtheatre.user.dto.DeleteUserRequest;
import com.dawnguys.findtheatre.user.dto.PasswordResetRequest;
import com.dawnguys.findtheatre.user.dto.SignupRequest;
import com.dawnguys.findtheatre.user.dto.UserResponse;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private AuthService authService;

    @InjectMocks
    private UserService userService;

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
        User user = new User("social@example.com", AuthProvider.GOOGLE, "google-1");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    // ---------- signup ----------

    @Test
    void 회원가입_이메일_인증_완료_후_중복없으면_성공한다() {
        SignupRequest request = new SignupRequest("new@example.com", "password1");
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password1")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 2L);
            return saved;
        });

        UserResponse response = userService.signup(request);

        assertThat(response.email()).isEqualTo("new@example.com");
        verify(emailVerificationService).checkVerified("new@example.com");
    }

    @Test
    void 회원가입_이메일_미인증이면_중복체크_없이_즉시_거부된다() {
        SignupRequest request = new SignupRequest("victim@example.com", "password1");
        Mockito.doThrow(new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED))
                .when(emailVerificationService).checkVerified("victim@example.com");

        BusinessException exception = catchThrowableOfType(
                () -> userService.signup(request), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED);
        verify(userRepository, never()).findByEmail(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void 회원가입_인증완료_순서가_중복체크보다_먼저다() {
        SignupRequest request = new SignupRequest("ordered@example.com", "password1");
        when(userRepository.findByEmail("ordered@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password1")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        userService.signup(request);

        InOrder inOrder = Mockito.inOrder(emailVerificationService, userRepository);
        inOrder.verify(emailVerificationService).checkVerified("ordered@example.com");
        inOrder.verify(userRepository).findByEmail("ordered@example.com");
    }

    @Test
    void 회원가입_인증완료_후_이미_가입된_이메일이면_거부된다() {
        SignupRequest request = new SignupRequest("exists@example.com", "password1");
        when(userRepository.findByEmail("exists@example.com")).thenReturn(Optional.of(localUser()));

        BusinessException exception = catchThrowableOfType(
                () -> userService.signup(request), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_EMAIL);
        verify(userRepository, never()).save(any());
    }

    @Test
    void 회원가입_동시_가입_레이스_컨디션이면_DB_제약으로_거부된다() {
        SignupRequest request = new SignupRequest("race@example.com", "password1");
        when(userRepository.findByEmail("race@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password1")).thenReturn("encoded");
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        BusinessException exception = catchThrowableOfType(
                () -> userService.signup(request), BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_EMAIL);
    }

    // ---------- changePassword ----------

    @Test
    void 비밀번호_변경_성공하면_세션이_로그아웃된다() {
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("current", "encodedPassword")).thenReturn(true);
        when(passwordEncoder.matches("newPassword1", "encodedPassword")).thenReturn(false);
        when(passwordEncoder.encode("newPassword1")).thenReturn("newEncoded");

        userService.changePassword(USER_ID, new ChangePasswordRequest("current", "newPassword1"));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCommit());

        verify(authService).logout(USER_ID);
    }

    @Test
    void 비밀번호_변경_현재_비밀번호가_틀리면_거부된다() {
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);

        BusinessException exception = catchThrowableOfType(
                () -> userService.changePassword(USER_ID, new ChangePasswordRequest("wrong", "newPassword1")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_CURRENT_PASSWORD);
    }

    @Test
    void 비밀번호_변경_새_비밀번호가_기존과_같으면_거부된다() {
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("current", "encodedPassword")).thenReturn(true);

        BusinessException exception = catchThrowableOfType(
                () -> userService.changePassword(USER_ID, new ChangePasswordRequest("current", "current")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.SAME_AS_OLD_PASSWORD);
    }

    @Test
    void 비밀번호_변경_소셜계정은_비밀번호가_없어_거부된다() {
        User user = socialUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

        BusinessException exception = catchThrowableOfType(
                () -> userService.changePassword(USER_ID, new ChangePasswordRequest("아무거나", "newPassword1")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.NO_PASSWORD_SET);
    }

    // ---------- resetPassword ----------

    @Test
    void 비밀번호_재설정_이메일_인증_완료_후_성공한다() {
        User user = localUser();
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("newPassword1", "encodedPassword")).thenReturn(false);
        when(passwordEncoder.encode("newPassword1")).thenReturn("newEncoded");

        userService.resetPassword(new PasswordResetRequest("test@example.com", "newPassword1"));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCommit());

        verify(emailVerificationService).checkVerified("test@example.com");
        verify(authService).logout(USER_ID);
    }

    @Test
    void 비밀번호_재설정_이메일_미인증이면_거부된다() {
        Mockito.doThrow(new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED))
                .when(emailVerificationService).checkVerified("test@example.com");

        BusinessException exception = catchThrowableOfType(
                () -> userService.resetPassword(new PasswordResetRequest("test@example.com", "newPassword1")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED);
        verify(userRepository, never()).findByEmail(any());
    }

    @Test
    void 비밀번호_재설정_소셜계정이면_거부된다() {
        User user = socialUser();
        when(userRepository.findByEmail("social@example.com")).thenReturn(Optional.of(user));

        BusinessException exception = catchThrowableOfType(
                () -> userService.resetPassword(new PasswordResetRequest("social@example.com", "newPassword1")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.NO_PASSWORD_SET);
    }

    // ---------- deleteUser ----------

    @Test
    void 탈퇴_로컬계정_비밀번호가_맞으면_성공한다() {
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("correct", "encodedPassword")).thenReturn(true);

        userService.deleteUser(USER_ID, new DeleteUserRequest("correct"));

        verify(userRepository).delete(user);
        verify(authService).logout(USER_ID);
    }

    @Test
    void 탈퇴_로컬계정_비밀번호가_틀리면_거부된다() {
        User user = localUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encodedPassword")).thenReturn(false);

        BusinessException exception = catchThrowableOfType(
                () -> userService.deleteUser(USER_ID, new DeleteUserRequest("wrong")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_CURRENT_PASSWORD);
        verify(userRepository, never()).delete(any());
    }

    @Test
    void 탈퇴_소셜계정은_비밀번호_확인_없이_삭제된다() {
        User user = socialUser();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

        userService.deleteUser(USER_ID, new DeleteUserRequest(null));

        verify(userRepository).delete(user);
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void 탈퇴_존재하지_않는_사용자면_예외가_발생한다() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        BusinessException exception = catchThrowableOfType(
                () -> userService.deleteUser(USER_ID, new DeleteUserRequest("아무거나")),
                BusinessException.class);

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
    }
}