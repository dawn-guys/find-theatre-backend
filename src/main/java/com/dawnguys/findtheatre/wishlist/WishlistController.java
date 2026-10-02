package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.common.response.SliceResponse;
import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.wishlist.dto.WishlistCalendarResponse;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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

	// userId는 요청에서 받지 않고 인증 정보에서만 꺼낸다. 다른 사용자의 찜을 조회할 방법이 없어야 한다.
	@Operation(summary = "찜 목록 조회 (무한 스크롤)",
			description = "로그인 사용자가 찜한 공연 전체. 종료되지 않은 공연(공연 중 + 공연 예정)이 먼저, 종료된 공연이 나중이고, "
					+ "그룹 안에서는 최근에 찜한 순이다. 총 개수는 세지 않고 hasNext만 내려준다. "
					+ "스크롤 도중 찜/취소로 생길 수 있는 페이지 간 중복은 프론트가 공연 id로 dedupe한다는 전제다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "400", description = "page가 음수이거나 size가 1~50 범위를 벗어남",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/invalid-page-size",
							  "title": "Invalid Page Size",
							  "status": 400,
							  "detail": "size는 1 이상 50 이하여야 합니다.",
							  "instance": "/api/wishlists"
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
							  "instance": "/api/wishlists"
							}""")))
	@GetMapping
	public ResponseEntity<SliceResponse<WishlistItemResponse>> getWishlists(
			@AuthenticationPrincipal Long userId,
			@Parameter(description = "0부터 시작하는 페이지 번호", example = "0")
			@RequestParam(defaultValue = "0") int page,
			@Parameter(description = "페이지 크기 (1~50)", example = "20")
			@RequestParam(defaultValue = "20") int size) {
		return ResponseEntity.ok(wishlistService.getWishlists(userId, page, size));
	}

	@Operation(summary = "찜 캘린더 조회 (월별)",
			description = "찜한 공연 중 공연 기간이 해당 월에 걸치는 것만 반환한다. 페이징 없이 전체를 최근 찜순으로 내려주고, "
					+ "날짜별 그룹핑은 프론트가 한다. 월간/주간 캘린더, 바텀시트, 홈의 '오늘 나의 공연'이 이 응답 하나를 함께 쓴다. "
					+ "showDays는 공연하는 요일(MONDAY~SUNDAY), showsOnHolidays는 공휴일 공연 여부다. "
					+ "프론트는 공연 기간 중 요일이 showDays에 있거나, 공휴일(GET /api/holidays)이면서 showsOnHolidays인 날에 표시한다. "
					+ "showDays가 null이면 공연하는 날을 알 수 없으므로 기간 전체에 표시한다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "400", description = "month가 yyyy-MM 형식이 아니거나 누락됨",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = {
							@ExampleObject(name = "형식 오류", value = """
									{
									  "type": "https://showmoa.app/errors/invalid-month-format",
									  "title": "Invalid Month Format",
									  "status": 400,
									  "detail": "month는 yyyy-MM 형식이어야 합니다. 예: 2026-09",
									  "instance": "/api/wishlists/calendar"
									}"""),
							@ExampleObject(name = "파라미터 누락", value = """
									{
									  "type": "https://showmoa.app/errors/missing-parameter",
									  "title": "Missing Parameter",
									  "status": 400,
									  "detail": "필수 파라미터가 누락되었습니다: month",
									  "instance": "/api/wishlists/calendar"
									}""")}))
	@ApiResponse(responseCode = "401", description = "미인증",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/unauthorized",
							  "title": "Unauthorized",
							  "status": 401,
							  "detail": "인증이 필요합니다. 로그인 후 다시 시도해주세요.",
							  "instance": "/api/wishlists/calendar"
							}""")))
	@GetMapping("/calendar")
	public ResponseEntity<List<WishlistCalendarResponse>> getWishlistCalendar(
			@AuthenticationPrincipal Long userId,
			@Parameter(description = "캘린더 월 (yyyy-MM)", example = "2026-09", required = true)
			@RequestParam String month) {
		return ResponseEntity.ok(wishlistService.getWishlistCalendar(userId, month));
	}
}
