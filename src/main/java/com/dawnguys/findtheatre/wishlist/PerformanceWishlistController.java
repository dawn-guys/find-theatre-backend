package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 찜은 "그 공연에 달린 하위 자원"이라 공연 경로 아래에 둔다. 조회(찜 목록/캘린더)는 사용자 기준
 * 자원이라 WishlistController(/api/wishlists)에 있다.
 *
 * <p>상태 코드를 ResponseEntity로 런타임에 만들면 springdoc이 값을 읽을 수 없어 Swagger에 전부
 * 200으로 표시된다. 실제 코드와 문서가 어긋나지 않도록 @ApiResponse로 명시한다.
 */
@Tag(name = "Wishlist", description = "공연 찜(좋아요) API - 로그인 필요")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/performances/{performanceId}/wishlist")
@RequiredArgsConstructor
public class PerformanceWishlistController {

	private final WishlistService wishlistService;

	@Operation(summary = "찜 추가",
			description = "성공 시 201(본문 없음). 공연이 없으면 404, 이미 찜한 공연이면 409. 종료된 공연도 찜할 수 있다. "
					+ "프론트가 낙관적 업데이트를 쓰지 않으므로 409를 성공으로 뭉개지 않는다.")
	@ApiResponse(responseCode = "201", description = "찜 추가 성공 (본문 없음)",
			content = @Content)
	@ApiResponse(responseCode = "400", description = "performanceId가 숫자가 아님",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/invalid-parameter",
							  "title": "Invalid Parameter",
							  "status": 400,
							  "detail": "요청 파라미터 값이 올바르지 않습니다.",
							  "instance": "/api/performances/abc/wishlist"
							}""")))
	@ApiResponse(responseCode = "401", description = "미인증",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/unauthorized",
							  "title": "Unauthorized",
							  "status": 401,
							  "detail": "인증이 필요합니다. 로그인 후 다시 시도해주세요.",
							  "instance": "/api/performances/12/wishlist"
							}""")))
	@ApiResponse(responseCode = "404", description = "존재하지 않는 공연",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/performance-not-found",
							  "title": "Performance Not Found",
							  "status": 404,
							  "detail": "존재하지 않는 공연입니다.",
							  "instance": "/api/performances/99999/wishlist"
							}""")))
	@ApiResponse(responseCode = "409", description = "이미 찜한 공연",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/wishlist-already-exists",
							  "title": "Wishlist Already Exists",
							  "status": 409,
							  "detail": "이미 찜한 공연입니다.",
							  "instance": "/api/performances/12/wishlist"
							}""")))
	@PostMapping
	public ResponseEntity<Void> addWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		wishlistService.addWishlist(userId, performanceId);
		return ResponseEntity.status(HttpStatus.CREATED).build();
	}

	@Operation(summary = "찜 취소",
			description = "찜 목록의 하트 해제, 상세 페이지의 좋아요 취소에 쓴다. 성공 시 204(본문 없음), "
					+ "찜하지 않은 공연이면 404. 종료된 공연도 취소할 수 있다.")
	@ApiResponse(responseCode = "204", description = "찜 취소 성공 (본문 없음)",
			content = @Content)
	@ApiResponse(responseCode = "400", description = "performanceId가 숫자가 아님",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "미인증",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/unauthorized",
							  "title": "Unauthorized",
							  "status": 401,
							  "detail": "인증이 필요합니다. 로그인 후 다시 시도해주세요.",
							  "instance": "/api/performances/12/wishlist"
							}""")))
	@ApiResponse(responseCode = "404",
			description = "찜하지 않은 공연. 찜 내역 기준으로 조회하므로 공연이 없을 때도 같은 응답이다.",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/wishlist-not-found",
							  "title": "Wishlist Not Found",
							  "status": 404,
							  "detail": "찜하지 않은 공연입니다.",
							  "instance": "/api/performances/12/wishlist"
							}""")))
	@DeleteMapping
	public ResponseEntity<Void> removeWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		wishlistService.removeWishlist(userId, performanceId);
		return ResponseEntity.noContent().build();
	}
}
