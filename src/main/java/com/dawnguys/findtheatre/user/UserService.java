package com.dawnguys.findtheatre.user;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.auth.email.EmailVerificationService;
import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import com.dawnguys.findtheatre.user.dto.ChangePasswordRequest;
import com.dawnguys.findtheatre.user.dto.DeleteUserRequest;
import com.dawnguys.findtheatre.user.dto.PasswordResetRequest;
import com.dawnguys.findtheatre.user.dto.SignupRequest;
import com.dawnguys.findtheatre.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class UserService {

        private final UserRepository userRepository;
        private final UserOAuthAccountRepository userOAuthAccountRepository;
        private final PasswordEncoder passwordEncoder;
        private final EmailVerificationService emailVerificationService;
        private final AuthService authService;

        @Transactional
        public UserResponse signup(SignupRequest request) {
                String email = EmailNormalizer.normalize(request.email());

                if (userRepository.findByEmail(email).isPresent()) {
                        throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
                }

                emailVerificationService.checkVerified(email);

                String encodedPassword = passwordEncoder.encode(request.password());
                User user = new User(email, encodedPassword);

                try {
                        User savedUser = userRepository.save(user);
                        return UserResponse.from(savedUser);
                } catch (DataIntegrityViolationException e) {
                        throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
                }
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
                String email = EmailNormalizer.normalize(request.email());

                emailVerificationService.checkVerified(email);

                User user = userRepository.findByEmail(email)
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

                if (user.getPassword() != null) {
                        if (request.password() == null
                                        || !passwordEncoder.matches(request.password(), user.getPassword())) {
                                throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
                        }
                }

                // 연동된 소셜 계정(user_oauth_accounts)을 먼저 지우지 않으면
                // user_id 외래키 제약 때문에 사용자 삭제가 실패한다.
                // SQL의 ON DELETE CASCADE는 안전망이고, 명시적으로 지우는 쪽을 기본으로 둔다
                // (영속성 컨텍스트/테스트 환경에서 DB 트리거에만 의존하지 않기 위함).
                userOAuthAccountRepository.deleteAllByUser_Id(id);

                userRepository.delete(user);
                authService.logout(id);
        }

        private User findUserById(Long id) {
                return userRepository.findById(id)
                                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        }
}