package com.dawnguys.findtheatre.theatre;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/theatres")
@RequiredArgsConstructor
public class TheatreController {

	private final TheatreService theatreService;

	@GetMapping
	public List<TheatreMapResponse> getTheatresForMap() {
		return theatreService.getAllForMap();
	}

	@GetMapping("/{id}/performances")
	public List<PerformanceResponse> getPerformancesByTheatre(@PathVariable Long id) {
		return theatreService.getPerformancesByTheatre(id);
	}

}
