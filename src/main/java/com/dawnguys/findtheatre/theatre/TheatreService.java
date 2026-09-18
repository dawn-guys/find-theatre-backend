package com.dawnguys.findtheatre.theatre;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dawnguys.findtheatre.performance.Performance;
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
		List<Theatre> theatres = theatreRepository.findAll(); 
		// theatreRepository에서 다 가지고 theatres에 담음.
		return buildMapResponses(theatres);
	}

	@Transactional(readOnly = true)
	public List<TheatreMapResponse> getForMapInBounds(Double swLat, Double swLng, Double neLat, Double neLng) {
		List<Theatre> theatres = 
		theatreRepository.findByLatitudeBetweenAndLongitudeBetween(swLat, neLat, swLng, neLng);
		
		return buildMapResponses(theatres);
	}
	/* 프론트에서 넘겨받은 사각형 화면의 남서쪽/북동쪽 좌표(swLat, swLng, neLat, neLng)를 기준으로,
	그 사각형 범위(지도화면) 안에 위도/경도가 포함된 극장들을 DB에서 조회하고,
	각 극장에 진행중 공연 개수를 붙여서(buildMapResponses) 반환" */


	private List<TheatreMapResponse> buildMapResponses(List<Theatre> theatres) {
		List<Long> theatreIds = theatres.stream().map(Theatre::getId).toList(); 
		// theatres에 있는 극장 데이터를 순서대로 id기준으로 변환하여 theatreIds에 리스트형식으로 담음.

		Map<Long, List<Performance>> performancesByTheatreId = performanceRepository
			.findByTheatreIdIn(theatreIds).stream()
			.collect(Collectors.groupingBy(p -> p.getTheatre().getId()));
			// performanceRepository 에서 theatreIds 를 이용하여 각 공연 데이터 내에 
			// 같은 극장 id를 가지고 있는 공연을 그룹화하여 performancesByTheatreId 에 담음.
		
		return theatres.stream()
			.map(theatre -> TheatreMapResponse.of(
				theatre,
				performancesByTheatreId.getOrDefault(theatre.getId(), List.of()))).toList();
		// "theatres에 있는 데이터를 하나씩 TheatreMapResponse로 변환.
		// 여기서 of는 변환이 아닌 재구성, 조립한다는 의미.
		// 즉 theatre(극장) 하나와, 그 극장에 해당하는 공연 리스트(performancesByTheatreId에서 극장ID로 꺼낸 것)
		// 두 가지를 조립하여 하나의 객체로 만듬. 그 객체를 리스트 형식으로 만들어 반환."
	}

	@Transactional(readOnly = true)
	public List<PerformanceResponse> getPerformancesByTheatre(Long theatreId) {
		return performanceRepository.findByTheatreId(theatreId).stream()
				// 극장별 공연 목록은 비로그인도 조회 가능한 API라 찜 여부는 항상 false.
				.map(performance -> PerformanceResponse.of(performance, false))
				.toList();
	}

}
