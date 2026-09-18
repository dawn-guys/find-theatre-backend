package com.dawnguys.findtheatre.auth.dto;

public record LoginRequest(
        String email,
        String password) {
}