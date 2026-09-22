package com.dawnguys.findtheatre.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record OAuthExchangeRequest(
        @NotBlank(message = "코드는 필수입니다.") String code) {
}