package com.dawnguys.findtheatre.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserOAuthAccountRepository extends JpaRepository<UserOAuthAccount, Long> {
    Optional<UserOAuthAccount> findByProviderAndProviderId(AuthProvider provider, String providerId);

    // 회원 탈퇴 시 users 삭제 전에 연동된 소셜 계정을 먼저 지우기 위한 메서드.
    // UserOAuthAccount.user(ManyToOne)를 거쳐 User.id로 찾는 파생 삭제 쿼리.
    void deleteAllByUser_Id(Long userId);
}