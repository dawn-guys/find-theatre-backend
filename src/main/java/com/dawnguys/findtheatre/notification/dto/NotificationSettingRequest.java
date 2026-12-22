package com.dawnguys.findtheatre.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record NotificationSettingRequest(
		@Schema(description = "시작 알림 사용 여부", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "시작 알림 사용 여부는 필수입니다.") Boolean startReminder,
		@Schema(description = "종료 임박 알림 사용 여부", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "종료 임박 알림 사용 여부는 필수입니다.") Boolean endReminder) {
}
