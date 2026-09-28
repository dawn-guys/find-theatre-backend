package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemResponse;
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
			description = "성공 시 201, 본문에 방금 만든 찜 항목(찜 목록과 같은 모양)을 담아 준다. 재조회 없이 목록에 끼워 넣을 수 있다. "
					+ "공연이 없으면 404, 이미 찜한 공연이면 409다. 종료된 공연도 찜할 수 있다.\n\n"
					+ "낙관적 업데이트를 쓸 때: **409는 되돌리지 않아도 된다.** 이미 찜한 상태라는 뜻이라 "
					+ "원하는 결과가 이미 달성돼 있다(더블 탭이나 다른 기기에서 먼저 찜한 경우). "
					+ "되돌려야 하는 건 404(공연 없음)와 401뿐이다. "
					+ "서버는 409를 200으로 뭉개지 않고 그대로 내려주므로, 어느 쪽인지 프론트가 구분할 수 있다.")
	@ApiResponse(responseCode = "201", description = "찜 추가 성공. 본문은 찜 목록 항목과 같은 스키마다.",
			content = @Content(mediaType = "application/json",
					schema = @Schema(implementation = WishlistItemResponse.class),
					examples = @ExampleObject(value = """
							{
							  "performanceId": 12,
							  "name": "레미제라블",
							  "posterUrl": "https://www.kopis.or.kr/upload/pfmPoster/PF_PF123456_240101.jpg",
							  "genre": "뮤지컬",
							  "status": "ONGOING",
							  "startDate": "2026-09-01",
							  "endDate": "2026-12-31",
							  "wishedAt": "2026-09-29T03:16:16+09:00",
							  "isWished": true
							}""")))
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
	public ResponseEntity<WishlistItemResponse> addWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(wishlistService.addWishlist(userId, performanceId));
	}

	@Operation(summary = "찜 취소",
			description = "찜 목록의 하트 해제, 상세 페이지의 좋아요 취소에 쓴다. 성공 시 204(본문 없음). "
					+ "종료된 공연도 취소할 수 있다.\n\n"
					+ "404는 type으로 두 경우를 구분한다. `wishlist-not-found`는 이미 찜이 없는 것이라 "
					+ "**낙관적 업데이트를 되돌리지 않아도 된다**(원하는 결과가 이미 달성됨). "
					+ "`performance-not-found`는 공연 자체가 없는 것이라 되돌리고 오류를 알려야 한다.")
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
			description = "type으로 구분한다. wishlist-not-found(이미 찜이 없음, 되돌리지 않아도 됨) / "
					+ "performance-not-found(공연 자체가 없음, 되돌려야 함)",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = {
							@ExampleObject(name = "이미 찜이 없음", value = """
									{
									  "type": "https://showmoa.app/errors/wishlist-not-found",
									  "title": "Wishlist Not Found",
									  "status": 404,
									  "detail": "찜하지 않은 공연입니다.",
									  "instance": "/api/performances/12/wishlist"
									}"""),
							@ExampleObject(name = "공연 자체가 없음", value = """
									{
									  "type": "https://showmoa.app/errors/performance-not-found",
									  "title": "Performance Not Found",
									  "status": 404,
									  "detail": "존재하지 않는 공연입니다.",
									  "instance": "/api/performances/99999/wishlist"
									}""")}))
	@DeleteMapping
	public ResponseEntity<Void> removeWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		wishlistService.removeWishlist(userId, performanceId);
		return ResponseEntity.noContent().build();
	}
}
