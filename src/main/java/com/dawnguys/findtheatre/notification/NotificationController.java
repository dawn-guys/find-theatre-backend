package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.notification.dto.NotificationResponse;
import com.dawnguys.findtheatre.notification.dto.UnreadCountResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notification", description = "로그인 사용자의 알림함 API")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "미인증",
		content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService notificationService;

	@Operation(summary = "알림 목록 조회", description = "최근 90일 알림을 최신순으로 최대 200개 반환한다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@GetMapping
	public ResponseEntity<List<NotificationResponse>> getNotifications(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(notificationService.getNotifications(userId));
	}

	@Operation(summary = "안 읽은 알림 개수 조회")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@GetMapping("/unread-count")
	public ResponseEntity<UnreadCountResponse> getUnreadCount(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(notificationService.getUnreadCount(userId));
	}

	@Operation(summary = "알림 하나 읽음 처리")
	@ApiResponse(responseCode = "204", description = "읽음 처리 성공")
	@ApiResponse(responseCode = "404", description = "내 알림을 찾을 수 없음 (NOTIFICATION_NOT_FOUND)",
			content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
	@PatchMapping("/{id}/read")
	public ResponseEntity<Void> markRead(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
		notificationService.markRead(userId, id);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "알림 전체 읽음 처리")
	@ApiResponse(responseCode = "204", description = "읽음 처리 성공")
	@PatchMapping("/read-all")
	public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal Long userId) {
		notificationService.markAllRead(userId);
		return ResponseEntity.noContent().build();
	}
}
