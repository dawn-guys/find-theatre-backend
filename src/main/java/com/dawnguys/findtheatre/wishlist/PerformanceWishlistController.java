package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
	@DeleteMapping
	public ResponseEntity<Void> removeWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		wishlistService.removeWishlist(userId, performanceId);
		return ResponseEntity.noContent().build();
	}
}
