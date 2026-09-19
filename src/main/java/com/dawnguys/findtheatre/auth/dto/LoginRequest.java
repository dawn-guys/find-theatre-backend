package com.dawnguys.findtheatre.auth.dto;

public record LoginRequest(
        String email,
        String password
) {
    public LoginRequest {
        if (email != null) {
            email = email.toLowerCase();
        }
    }
}