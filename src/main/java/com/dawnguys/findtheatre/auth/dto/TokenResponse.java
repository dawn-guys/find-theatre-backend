package com.dawnguys.findtheatre.auth.dto;

public record TokenResponse(
        String accessToken,
        String refreshToken) {
}