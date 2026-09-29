package com.dawnguys.findtheatre.theatre;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreSearchResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "Theatre", description = "극장/지도 조회 API")
@RestController
@RequestMapping("/api/theatres")
@RequiredArgsConstructor
public class TheatreController {

	private final TheatreService theatreService;

	@Operation(summary = "지도 마커용 극장 목록 조회")
	@GetMapping
	public List<TheatreMapResponse> getTheatresForMap(
			@RequestParam Double swLat,
			@RequestParam Double swLng,
			@RequestParam Double neLat,
			@RequestParam Double neLng,
			@RequestParam Double lat,
			@RequestParam Double lng) {
		return theatreService.getForMapInBounds(swLat, swLng, neLat, neLng, lat, lng);
	}

	// 로그인은 선택이지만, 토큰을 보내야 isWished가 채워지므로 자물쇠를 붙인다.
	@Operation(summary = "극장별 공연 목록 조회",
			description = "로그인 선택. isWished: 로그인 사용자가 찜한 공연인지 여부. 공연 상세와 같은 찜 내역을 본다. 비로그인이면 false.")
	@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
	@GetMapping("/{id}/performances")
	public List<PerformanceResponse> getPerformancesByTheatre(
			@PathVariable Long id,
			@AuthenticationPrincipal Long userId) {
		return theatreService.getPerformancesByTheatre(id, userId);
	}

	@Operation(summary = "극장/공연명/지역 통합 검색")
	@GetMapping("/search")
	public TheatreSearchResponse searchTheatres(
			@RequestParam String keyword,
			@RequestParam Double lat,
			@RequestParam Double lng) {
		return theatreService.searchTheatres(keyword, lat, lng);
	}
}