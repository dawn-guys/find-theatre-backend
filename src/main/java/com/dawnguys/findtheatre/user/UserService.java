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
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class UserService {

        private final UserRepository userRepository;
        private final PasswordEncoder passwordEncoder;
        private final EmailVerificationService emailVerificationService;
        private final AuthService authService;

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
                        }
                });
        }

        @Transactional
        public void deleteUser(Long id, DeleteUserRequest request) {
                User user = findUserById(id);

                // 소셜 로그인 전용 계정은 비밀번호가 없어 확인할 방법이 없다.
                // 이미 JWT 인증을 통과한 상태이므로, 비밀번호가 있는 계정만 추가로 비밀번호 확인을 요구한다.
                // request.password()가 null일 수 있으므로(DeleteUserRequest는 @NotBlank 없음),
                // passwordEncoder.matches()에 null을 넘기지 않도록 먼저 null 체크를 한다.
                if (user.getPassword() != null) {
                        if (request.password() == null
                                        || !passwordEncoder.matches(request.password(), user.getPassword())) {
                                throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
                        }
                }

                userRepository.delete(user);
                authService.logout(id);
        }

        private User findUserById(Long id) {
                return userRepository.findById(id)
                                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        }
}