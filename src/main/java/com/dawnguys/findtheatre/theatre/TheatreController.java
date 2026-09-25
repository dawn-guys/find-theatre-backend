package com.dawnguys.findtheatre.theatre;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreSearchResponse;

import io.swagger.v3.oas.annotations.Operation;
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
			@RequestParam(required = false) Double swLat,
			@RequestParam(required = false) Double swLng,
			@RequestParam(required = false) Double neLat,
			@RequestParam(required = false) Double neLng,
			@RequestParam(required = false) Double lat,
			@RequestParam(required = false) Double lng) {
		if (swLat == null || swLng == null || neLat == null || neLng == null) {
			throw new BusinessException(ErrorCode.INVALID_BOUNDS);
		}
		return theatreService.getForMapInBounds(swLat, swLng, neLat, neLng, lat, lng);
	}

	@Operation(summary = "극장별 공연 목록 조회")
	@GetMapping("/{id}/performances")
	public List<PerformanceResponse> getPerformancesByTheatre(@PathVariable Long id) {
		return theatreService.getPerformancesByTheatre(id);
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