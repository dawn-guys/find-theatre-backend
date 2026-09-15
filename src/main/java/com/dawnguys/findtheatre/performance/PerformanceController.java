package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.performance.dto.PerformanceListResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/performances")
@RequiredArgsConstructor
public class PerformanceController {

	private final PerformanceService performanceService;

	@GetMapping
	public ResponseEntity<Page<PerformanceListResponse>> getPerformances(Pageable pageable) {
		return ResponseEntity.ok(performanceService.getPerformances(pageable));
	}

	@GetMapping("/{id}")
	public ResponseEntity<PerformanceResponse> getPerformance(@PathVariable Long id) {
		return ResponseEntity.ok(performanceService.getPerformance(id));
	}
}