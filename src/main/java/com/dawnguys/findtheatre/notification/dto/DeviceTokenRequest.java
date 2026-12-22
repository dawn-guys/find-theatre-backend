package com.dawnguys.findtheatre.notification.dto;

import com.dawnguys.findtheatre.notification.DeviceToken;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// FCM 토큰의 문자 범위에 맞추고 PostgreSQL 유니크 B-tree 항목 한도를 넘지 않도록 ASCII 2048자로 제한한다.
public record DeviceTokenRequest(
		@Schema(description = "기기 토큰", requiredMode = Schema.RequiredMode.REQUIRED, example = "tok-1")
		@NotBlank(message = "기기 토큰은 필수입니다.")
		@Size(max = DeviceToken.MAX_TOKEN_LENGTH, message = "기기 토큰은 {max}자 이하여야 합니다.")
		@Pattern(regexp = "^[\\x21-\\x7E]+$", message = "기기 토큰은 공백 없는 ASCII 문자만 사용할 수 있습니다.")
		String token) {
}
