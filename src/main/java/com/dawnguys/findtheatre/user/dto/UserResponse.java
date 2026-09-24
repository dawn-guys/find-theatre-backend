package com.dawnguys.findtheatre.user.dto;

import com.dawnguys.findtheatre.user.User;

public record UserResponse(
        Long id,
        String email,
        boolean hasPassword) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getPassword() != null);
    }
}