package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.wishlist.dto.WishlistResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Wishlist", description = "공연 찜(좋아요) API - 로그인 필요")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/wishlists")
@RequiredArgsConstructor
public class WishlistController {

	private final WishlistService wishlistService;

	@Operation(summary = "찜 추가", description = "성공 시 201. 이미 찜한 공연이면 409, 공연이 없으면 404.")
	@PostMapping("/{performanceId}")
	public ResponseEntity<Void> addWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		wishlistService.addWishlist(userId, performanceId);
		return ResponseEntity.status(HttpStatus.CREATED).build();
	}

	@Operation(summary = "찜 삭제", description = "찜 목록의 하트 해제, 상세 페이지의 좋아요 취소에 사용. 성공 시 204, 찜하지 않은 공연이면 404.")
	@DeleteMapping("/{performanceId}")
	public ResponseEntity<Void> removeWishlist(
			@AuthenticationPrincipal Long userId,
			@PathVariable Long performanceId) {
		wishlistService.removeWishlist(userId, performanceId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "찜 목록 조회",
			description = "파라미터 없음: 전체 / month: 공연 기간이 해당 월과 겹치는 공연 / date: 해당 날짜가 공연 기간에 포함되는 공연. "
					+ "month와 date를 함께 보내면 400. 공연 시작일 오름차순.")
	@GetMapping
	public ResponseEntity<List<WishlistResponse>> getWishlists(
			@AuthenticationPrincipal Long userId,
			@Parameter(description = "캘린더 월 (yyyy-MM)", example = "2026-09")
			@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
			@Parameter(description = "날짜 (yyyy-MM-dd)", example = "2026-09-17")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return ResponseEntity.ok(wishlistService.getWishlists(userId, month, date));
	}
}
