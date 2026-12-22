package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.notification.dto.NotificationSettingRequest;
import com.dawnguys.findtheatre.notification.dto.NotificationSettingResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "NotificationSetting", description = "로그인 사용자의 공연 알림 설정 API")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "미인증",
		content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@RestController
@RequestMapping("/api/notification-settings")
@RequiredArgsConstructor
public class NotificationSettingController {

	private final NotificationSettingService notificationSettingService;

	@Operation(summary = "알림 설정 조회", description = "저장한 설정이 없으면 시작 알림과 종료 임박 알림이 모두 켜져 있다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@GetMapping
	public ResponseEntity<NotificationSettingResponse> getSettings(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(notificationSettingService.getSettings(userId));
	}

	@Operation(summary = "알림 설정 변경", description = "시작 알림과 종료 임박 알림의 설정을 함께 저장한다.")
	@ApiResponse(responseCode = "204", description = "저장 성공")
	@ApiResponse(responseCode = "400", description = "요청 본문이 잘못되었거나 필수 값이 빠짐",
			content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
	@PutMapping
	public ResponseEntity<Void> updateSettings(@AuthenticationPrincipal Long userId,
			@Valid @RequestBody NotificationSettingRequest request) {
		notificationSettingService.updateSettings(userId, request);
		return ResponseEntity.noContent().build();
	}
}
