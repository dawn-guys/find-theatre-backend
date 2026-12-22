package com.dawnguys.findtheatre.notification.dto;

import com.dawnguys.findtheatre.common.util.KstTime;
import com.dawnguys.findtheatre.notification.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

public record NotificationResponse(
		Long id,
		NotificationType type,
		Long performanceId,
		String performanceName,
		String message,
		boolean read,
		@Schema(type = "string", format = "date-time", description = "한국 표준시", example = "2026-12-20T10:00:00+09:00")
		OffsetDateTime createdAt) {

	public NotificationResponse(Long id, NotificationType type, Long performanceId, String performanceName,
			String message, boolean read, LocalDateTime createdAt) {
		this(id, type, performanceId, performanceName, message, read, KstTime.toOffsetDateTime(createdAt));
	}
}
