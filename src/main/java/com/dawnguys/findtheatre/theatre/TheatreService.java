package com.dawnguys.findtheatre.theatre;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TheatreService {

	private final TheatreRepository theatreRepository;
	private final PerformanceRepository performanceRepository;

	@Transactional(readOnly = true)
	public List<TheatreMapResponse> getAllForMap() {
		return theatreRepository.findAll().stream()
				.map(TheatreMapResponse::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public List<PerformanceResponse> getPerformancesByTheatre(Long theatreId) {
		return performanceRepository.findByTheatreId(theatreId).stream()
				.map(PerformanceResponse::from)
				.toList();
	}

}
