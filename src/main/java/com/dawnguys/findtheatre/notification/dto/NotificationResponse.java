package com.dawnguys.findtheatre.notification.dto;

import com.dawnguys.findtheatre.notification.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

public record NotificationResponse(
		Long id,
		NotificationType type,
		Long performanceId,
		String performanceName,
		String message,
		boolean read,
		@Schema(type = "string", format = "", description = "오프셋 없는 한국 표준시", example = "2026-12-20T10:00:00")
		LocalDateTime createdAt) {
}
