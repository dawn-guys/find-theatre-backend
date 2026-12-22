package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.notification.dto.DeviceTokenRequest;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "DeviceToken", description = "로그인 사용자의 웹 푸시 기기 토큰 API")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "미인증",
		content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "400", description = "요청 본문 또는 토큰이 올바르지 않음",
		content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@RestController
@RequestMapping("/api/device-tokens")
@RequiredArgsConstructor
public class DeviceTokenController {

	private final DeviceTokenService deviceTokenService;

	@Operation(summary = "기기 토큰 등록", description = "토큰의 소유자와 마지막 등록 시각을 갱신한다. 사용자당 최근 토큰 10개를 유지한다.")
	@ApiResponse(responseCode = "204", description = "등록 성공")
	@PutMapping
	public ResponseEntity<Void> register(@AuthenticationPrincipal Long userId,
			@Valid @RequestBody DeviceTokenRequest request) {
		deviceTokenService.register(userId, request.token());
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "기기 토큰 삭제", description = "요청한 사용자가 소유한 토큰을 삭제한다.")
	@ApiResponse(responseCode = "204", description = "삭제 요청 처리 완료")
	@DeleteMapping
	public ResponseEntity<Void> delete(@AuthenticationPrincipal Long userId,
			@Valid @RequestBody DeviceTokenRequest request) {
		deviceTokenService.delete(userId, request.token());
		return ResponseEntity.noContent().build();
	}
}
