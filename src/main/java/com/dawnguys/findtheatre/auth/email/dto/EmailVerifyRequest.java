package com.dawnguys.findtheatre.auth.email.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record EmailVerifyRequest(
        @NotBlank(message = "이메일은 필수입니다.")
        @Email(message = "올바른 이메일 형식이 아닙니다.")
        String email,

        @NotBlank(message = "인증코드는 필수입니다.")
        String code
) {
    public EmailVerifyRequest {
        if (email != null) {
            email = email.toLowerCase();
        }
    }
}