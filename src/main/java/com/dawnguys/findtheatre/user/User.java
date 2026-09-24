package com.dawnguys.findtheatre.user;

import com.dawnguys.findtheatre.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(columnNames = { "provider", "provider_id" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 카카오처럼 이메일 없이 가입하는 소셜 로그인 제공자가 있어 null 허용.
    @Column(unique = true)
    private String email;

    // 소셜 로그인 사용자는 비밀번호가 없어서 null 허용.
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuthProvider provider;

    // 소셜 로그인 제공자가 발급하는 고유 식별자. LOCAL 가입은 null.
    private String providerId;

    public User(String email, String password) {
        this.email = email;
        this.password = password;
        this.provider = AuthProvider.LOCAL;
    }

    public User(String email, AuthProvider provider, String providerId) {
        this.email = email;
        this.provider = provider;
        this.providerId = providerId;
    }

    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    public boolean isSocialUser() {
        return provider != AuthProvider.LOCAL;
    }
}