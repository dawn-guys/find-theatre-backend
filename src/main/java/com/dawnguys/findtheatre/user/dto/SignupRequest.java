package com.dawnguys.findtheatre.user.dto;

public record SignupRequest(
        String email,
        String password
) {
}