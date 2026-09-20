package com.dawnguys.findtheatre.auth.dto;

import com.dawnguys.findtheatre.common.util.EmailNormalizer;

public record LoginRequest(
        String email,
        String password
) {
    public LoginRequest {
        email = EmailNormalizer.normalize(email);
    }
}