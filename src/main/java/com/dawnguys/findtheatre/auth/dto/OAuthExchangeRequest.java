package com.dawnguys.findtheatre.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record OAuthExchangeRequest(
                @NotBlank(message = "코드는 필수입니다.") String code,
                // RFC 7636: 43~128자의 unreserved 문자
                @NotBlank(message = "verifier는 필수입니다.") @Pattern(regexp = "^[A-Za-z0-9\\-._~]{43,128}$", message = "verifier 형식이 올바르지 않습니다.") String verifier) {
}