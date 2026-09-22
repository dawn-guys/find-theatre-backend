package com.dawnguys.findtheatre.auth.email.dto;

import com.dawnguys.findtheatre.common.util.EmailNormalizer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record EmailSendRequest(
        @NotBlank(message = "이메일은 필수입니다.")
        @Email(message = "올바른 이메일 형식이 아닙니다.")
        String email
) {
    public EmailSendRequest {
        email = EmailNormalizer.normalize(email);
    }
}