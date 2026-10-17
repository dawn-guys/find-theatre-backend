package com.dawnguys.findtheatre.auth.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.email.dto.EmailPurpose;
import com.dawnguys.findtheatre.auth.email.dto.EmailSendRequest;
import com.dawnguys.findtheatre.auth.email.dto.EmailSendResponse;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class EmailVerificationControllerTest {

        private static final String EMAIL = "test@example.com";
        private static final String CLIENT_IP = "127.0.0.1";

        @Mock
        private EmailVerificationService emailVerificationService;

        @Mock
        private UserService userService;

        @Mock
        private HttpServletRequest httpServletRequest;

        @InjectMocks
        private EmailVerificationController emailVerificationController;

        @Test
        void 회원가입이고_이미_가입된_이메일이면_발송을_생략한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(true);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.SIGNUP), httpServletRequest);

                assertThat(response.getBody().sent()).isFalse();
                assertThat(response.getBody().emailExists()).isTrue();
                assertThat(response.getBody().expirationSeconds()).isZero();
                verify(emailVerificationService).admitAttempt(CLIENT_IP);
                verify(emailVerificationService, never()).issueCode(anyString());
        }

        @Test
        void 회원가입이고_새_이메일이면_정상_발송한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(false);
                when(emailVerificationService.issueCode(EMAIL)).thenReturn(300L);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.SIGNUP), httpServletRequest);

                assertThat(response.getBody().sent()).isTrue();
                assertThat(response.getBody().emailExists()).isFalse();
                assertThat(response.getBody().expirationSeconds()).isEqualTo(300L);
                verify(emailVerificationService).issueCode(EMAIL);
        }

        @Test
        void 비번재설정이고_가입된_이메일이면_정상_발송한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(true);
                when(userService.hasPassword(EMAIL)).thenReturn(true);
                when(emailVerificationService.issueCode(EMAIL)).thenReturn(300L);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.PASSWORD_RESET), httpServletRequest);

                assertThat(response.getBody().sent()).isTrue();
                assertThat(response.getBody().emailExists()).isTrue();
                verify(emailVerificationService).issueCode(EMAIL);
        }

        @Test
        void 비번재설정이고_가입안된_이메일이면_발송을_생략한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(false);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.PASSWORD_RESET), httpServletRequest);

                assertThat(response.getBody().sent()).isFalse();
                assertThat(response.getBody().emailExists()).isFalse();
                verify(emailVerificationService, never()).issueCode(anyString());
        }

        @Test
        void 비번재설정이고_소셜계정이면_발송을_생략한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(true);
                when(userService.hasPassword(EMAIL)).thenReturn(false);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.PASSWORD_RESET), httpServletRequest);

                assertThat(response.getBody().sent()).isFalse();
                assertThat(response.getBody().emailExists()).isTrue();
                verify(emailVerificationService, never()).issueCode(anyString());
        }

        @Test
        void 탈퇴이고_가입된_이메일이면_정상_발송한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(true);
                when(emailVerificationService.issueCode(EMAIL)).thenReturn(300L);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.WITHDRAWAL), httpServletRequest);

                assertThat(response.getBody().sent()).isTrue();
                verify(emailVerificationService).issueCode(EMAIL);
        }

        @Test
        void 탈퇴이고_가입안된_이메일이면_발송을_생략한다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                when(userService.existsByEmail(EMAIL)).thenReturn(false);

                ResponseEntity<EmailSendResponse> response = emailVerificationController.sendCode(
                                new EmailSendRequest(EMAIL, EmailPurpose.WITHDRAWAL), httpServletRequest);

                assertThat(response.getBody().sent()).isFalse();
                assertThat(response.getBody().emailExists()).isFalse();
                verify(emailVerificationService, never()).issueCode(anyString());
        }

        @Test
        void IP_제한에_걸리면_존재여부_확인도_발송도_하지_않는다() {
                when(httpServletRequest.getRemoteAddr()).thenReturn(CLIENT_IP);
                Mockito.doThrow(new BusinessException(ErrorCode.EMAIL_SEND_COOLDOWN))
                                .when(emailVerificationService).admitAttempt(CLIENT_IP);

                BusinessException exception = catchThrowableOfType(
                                () -> emailVerificationController.sendCode(
                                                new EmailSendRequest(EMAIL, EmailPurpose.SIGNUP), httpServletRequest),
                                BusinessException.class);

                assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_COOLDOWN);
                verify(userService, never()).existsByEmail(anyString());
                verify(emailVerificationService, never()).issueCode(anyString());
        }
}