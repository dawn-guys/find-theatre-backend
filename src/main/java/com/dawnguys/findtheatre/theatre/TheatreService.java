package com.dawnguys.findtheatre.theatre;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dawnguys.findtheatre.external.map.GeocodingClient;
import com.dawnguys.findtheatre.external.map.dto.NaverGeocodeAddress;
import com.dawnguys.findtheatre.theatre.dto.TheatreSearchResponse;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceSpecification;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TheatreService {

    private final TheatreRepository theatreRepository;
	private final PerformanceRepository performanceRepository;
	private final GeocodingClient geocodingClient;


	
	@Transactional(readOnly = true)
	public List<TheatreMapResponse> getAllForMap() {
		List<Theatre> theatres = theatreRepository.findAll(); 
		return buildMapResponses(theatres);
	}
	// 지도에 표시할 모든 극장을 가지고옴

	@Transactional(readOnly = true)
	public List<TheatreMapResponse> getForMapInBounds(Double swLat, Double swLng, Double neLat, Double neLng, Double lat, Double lng) {
		List<Theatre> theatres;
		if (lat != null && lng != null) {
			theatres = theatreRepository.findByBoundsOrderByDistance(swLat, neLat, swLng, neLng, lat, lng);
		} else {
			theatres = theatreRepository.findByLatitudeBetweenAndLongitudeBetween(swLat, neLat, swLng, neLng);
		}
			
		return buildMapResponses(theatres);
	}

	// 보여지는 화면에 표시할 극장을 가져옴

	private List<TheatreMapResponse> buildMapResponses(List<Theatre> theatres) {
		List<Long> theatreIds = theatres.stream().map(Theatre::getId).toList(); 
		LocalDate today = PerformanceStatus.today();

		Map<Long, List<Performance>> performancesByTheatreId = performanceRepository
			.findByTheatreIdIn(theatreIds).stream()
			.filter(p -> PerformanceStatus.of(p.getStartDate(), p.getEndDate(), today) == PerformanceStatus.ONGOING)
			.collect(Collectors.groupingBy(p -> p.getTheatre().getId()));

		Long nearestTheatreId = theatres.isEmpty() ? null : theatres.get(0).getId();
		
		return theatres.stream()
			.map(theatre -> TheatreMapResponse.of(
				theatre,
				performancesByTheatreId.getOrDefault(theatre.getId(), List.of()),
				theatre.getId().equals(nearestTheatreId))).toList();
	}
	// 극장:[공연1],[공연2] 형식으로 그루핑된 데이터를 가지고 옴. 첫화면과 검색시 현재 사용자 위치정보기반으로 가장 가까운 극장 호출

	@Transactional(readOnly = true)
	public List<PerformanceResponse> getPerformancesByTheatre(Long theatreId) {
		return performanceRepository.findByTheatreIdWithTicketingSites(theatreId).stream()
				// 극장별 공연 목록은 비로그인도 조회 가능한 API라 찜 여부는 항상 false.
				.map(performance -> PerformanceResponse.of(performance, false))
				.toList();
	}

	@Transactional(readOnly = true) //
	public TheatreSearchResponse searchTheatres(String keyword, Double lat, Double lng) {
		String normalizedKeyword = keyword.replaceAll("\\s+", "");

		List<Theatre> byName = theatreRepository.findByNameContainingIgnoreCase(normalizedKeyword);

		PerformanceSearchCondition condition = new PerformanceSearchCondition(keyword, null,  null, null, null, null, null);
		List<Performance> matchedPerformances = performanceRepository.findAll(PerformanceSpecification.from(condition));

		List<Theatre> byPerformance = matchedPerformances.stream().map(Performance::getTheatre).toList();
		List<Theatre> byRegion = theatreRepository.findBySidoContainingOrGugunContaining(normalizedKeyword, normalizedKeyword);

		Set<Long> seenIds = new HashSet<>();
		List<Theatre> merged = new ArrayList<>();

		for (Theatre theatre : byName) {
			if (seenIds.add(theatre.getId())) {
				merged.add(theatre);
			}
		}
		for (Theatre theatre : byPerformance) {
			if (seenIds.add(theatre.getId())) {
				merged.add(theatre);
			}
		}
		for (Theatre theatre : byRegion) {
			if (seenIds.add(theatre.getId())) {
				merged.add(theatre);
			}
		}

		List<Long> mergedIds = merged.stream().map(Theatre::getId).toList();

		if (mergedIds.isEmpty()) {
			List<NaverGeocodeAddress> addresses = geocodingClient.geocode(keyword);
			if (!addresses.isEmpty()) {
				NaverGeocodeAddress first = addresses.get(0);
				Double geoLat = Double.parseDouble(first.getY());
				Double geoLng = Double.parseDouble(first.getX());
				return TheatreSearchResponse.location(geoLat, geoLng);
			}
			return TheatreSearchResponse.theatres(List.of());
		}

		List<Theatre> sorted = theatreRepository.findByIdInOrderByDistance(mergedIds, lat, lng);

		return TheatreSearchResponse.theatres(buildMapResponses(sorted));
	}
}