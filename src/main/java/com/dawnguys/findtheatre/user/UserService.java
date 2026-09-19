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
                emailVerificationService.checkVerified(request.email());

                if (userRepository.findByEmail(request.email()).isPresent()) {
                        throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
                }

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

                if (!passwordEncoder.matches(request.password(), user.getPassword())) {
                        throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
                }

                userRepository.delete(user);
                authService.logout(id);
        }

        private User findUserById(Long id) {
                return userRepository.findById(id)
                                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        }
}