package com.dawnguys.findtheatre.theatre;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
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
		List<Theatre> theatres = theatreRepository.findAll(); 
		return buildMapResponses(theatres);
	}

	@Transactional(readOnly = true)
	public List<TheatreMapResponse> getForMapInBounds(Double swLat, Double swLng, Double neLat, Double neLng) {
		List<Theatre> theatres =
		theatreRepository.findByLatitudeBetweenAndLongitudeBetween(swLat, neLat, swLng, neLng);
		
		return buildMapResponses(theatres);
	}

	private List<TheatreMapResponse> buildMapResponses(List<Theatre> theatres) {
		List<Long> theatreIds = theatres.stream().map(Theatre::getId).toList(); 
		LocalDate today = PerformanceStatus.today();

		Map<Long, List<Performance>> performancesByTheatreId = performanceRepository
			.findByTheatreIdIn(theatreIds).stream()
			.filter(p -> PerformanceStatus.of(p.getStartDate(), p.getEndDate(), today) == PerformanceStatus.ONGOING)
			.collect(Collectors.groupingBy(p -> p.getTheatre().getId()));
		
		return theatres.stream()
			.map(theatre -> TheatreMapResponse.of(
				theatre,
				performancesByTheatreId.getOrDefault(theatre.getId(), List.of()))).toList();
	}

	@Transactional(readOnly = true)
	public List<PerformanceResponse> getPerformancesByTheatre(Long theatreId) {
		return performanceRepository.findByTheatreId(theatreId).stream()
				// 극장별 공연 목록은 비로그인도 조회 가능한 API라 찜 여부는 항상 false.
				.map(performance -> PerformanceResponse.of(performance, false))
				.toList();
	}

}
