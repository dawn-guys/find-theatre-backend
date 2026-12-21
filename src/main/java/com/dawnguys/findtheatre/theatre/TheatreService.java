package com.dawnguys.findtheatre.theatre;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.ArrayList;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.external.map.GeocodingClient;
import com.dawnguys.findtheatre.external.map.NaverLocalSearchClient;
import com.dawnguys.findtheatre.external.map.dto.NaverGeocodeAddress;
import com.dawnguys.findtheatre.external.map.dto.NaverLocalItem;
import com.dawnguys.findtheatre.theatre.dto.TheatreSearchResponse;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;
import com.dawnguys.findtheatre.wishlist.WishlistRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class TheatreService {

	private final TheatreRepository theatreRepository;
	private final PerformanceRepository performanceRepository;
	private final GeocodingClient geocodingClient;
	private final WishlistRepository wishlistRepository;
	private final NaverLocalSearchClient naverLocalSearchClient;

	// 보여지는 화면에 표시할 극장을 가져옴
	@Transactional(readOnly = true)
	public List<TheatreMapResponse> getForMapInBounds(Double swLat, Double swLng, Double neLat, Double neLng,
			Double lat, Double lng) {
		validateCoordinate(swLat, swLng);
		validateCoordinate(neLat, neLng);
		validateCoordinate(lat, lng);
		validateBounds(swLat, swLng, neLat, neLng);

		List<Theatre> theatres = theatreRepository.findByBoundsOrderByDistance(swLat, neLat, swLng, neLng, lat, lng);

		return buildMapResponses(theatres);
	}

	// 극장:[공연1],[공연2] 형식으로 그루핑된 데이터를 가지고 옴. 첫화면과 검색시 현재 사용자 위치정보기반으로 가장 가까운 극장 호출
	private List<TheatreMapResponse> buildMapResponses(List<Theatre> theatres) {
		List<Long> theatreIds = theatres.stream().map(Theatre::getId).toList();
		LocalDate today = PerformanceStatus.today();

		Map<Long, List<Performance>> performancesByTheatreId = performanceRepository
				.findByTheatreIdIn(theatreIds).stream()
				.filter(p -> PerformanceStatus.of(p.getStartDate(), p.getEndDate(), Boolean.TRUE.equals(p.getOpenRun()),
						today) != PerformanceStatus.ENDED)
				.collect(Collectors.groupingBy(p -> p.getTheatre().getId()));

		Long nearestTheatreId = theatres.isEmpty() ? null : theatres.get(0).getId();

		return theatres.stream()
				.map(theatre -> TheatreMapResponse.of(
						theatre,
						performancesByTheatreId.getOrDefault(theatre.getId(), List.of()),
						theatre.getId().equals(nearestTheatreId)))
				.toList();
	}

	// 티케팅사이트에 관련된 n+1 이슈 수정 코드(극장에 있는 티케팅사이트를 LAZY로 가져오는게 아닌 한번에 가져옴)
	/**
	 * @param userId 로그인 사용자 id. 비로그인이면 null이고 isWished는 모두 false다.
	 *               비로그인도 조회 가능한 API지만, 토큰을 보내면 공연 상세와 같은 기준으로 찜 여부를 채운다.
	 */
	@Transactional(readOnly = true)
	public List<PerformanceResponse> getPerformancesByTheatre(Long theatreId, Long userId) {
		if (!theatreRepository.existsById(theatreId)) {
			throw new BusinessException(ErrorCode.THEATRE_NOT_FOUND);
		}
		LocalDate today = PerformanceStatus.today();
		List<Performance> performances = performanceRepository.findByTheatreIdWithTicketingSites(theatreId).stream().filter(p -> PerformanceStatus.of(p.getStartDate(), p.getEndDate(), Boolean.TRUE.equals(p.getOpenRun()), today) != PerformanceStatus.ENDED).toList();
		Set<Long> wishedIds = findWishedIds(performances, userId);
		return performances.stream()
				.map(performance -> PerformanceResponse.of(performance, wishedIds.contains(performance.getId())))
				.toList();
	}

	// 공연마다 exists를 호출하면 N+1이 된다. 공연 id를 모아 한 번의 쿼리로 찜 여부를 가져온다.
	private Set<Long> findWishedIds(List<Performance> performances, Long userId) {
		if (userId == null || performances.isEmpty()) {
			return Set.of();
		}
		List<Long> performanceIds = performances.stream().map(Performance::getId).toList();
		return new HashSet<>(wishlistRepository.findWishedPerformanceIds(userId, performanceIds));
	}

	//지역명 -> 극장, 공연명 -> 주소 -> 역, 랜드마크 순으로 위치 검색
	public TheatreSearchResponse searchTheatres(String keyword, Double lat, Double lng) {
		validateCoordinate(lat, lng);

		if (keyword == null || keyword.isBlank()) {
			throw new BusinessException(ErrorCode.EMPTY_KEYWORD);

		}
		String normalizedKeyword = keyword.replaceAll("\\s+", "");
		String escapeKeyword = escapeLikePattern(normalizedKeyword);
		String regionKeyword = escapeLikePattern(RegionKeywordNormalizer.normalize(normalizedKeyword));

		
		//1순위 지역매칭
		List<Theatre> byRegion = theatreRepository.findBySidoContainingOrGugunContaining(regionKeyword, regionKeyword);
		Set<Long> mergedIds = new LinkedHashSet<>();

		if (!byRegion.isEmpty()) {
			for (Theatre theatre : byRegion) {
				mergedIds.add(theatre.getId());
			}
		} else {
			// 2순위 극장명 + 공연명 매칭 (지역매칭 없을 때만)
			List<Theatre> byName = theatreRepository.findByNameContainingIgnoreCase(escapeKeyword);
			List<Long> theatreIdsFromPerformance = performanceRepository
					.findDistinctTheatreIdByNameContaining(escapeKeyword);

			for (Theatre theatre : byName) {
				mergedIds.add(theatre.getId());
			}
			for (Long id : theatreIdsFromPerformance) {
				mergedIds.add(id);
			}
		}

			if (mergedIds.isEmpty()) {
				return resolveLocation(keyword)
					.map(point -> TheatreSearchResponse.location(point.lat(), point.lng()))
					.orElseGet(() -> TheatreSearchResponse.theatres(List.of()));
			}

			List<Theatre> sorted = theatreRepository.findByIdInOrderByDistance(new ArrayList<>(mergedIds), lat, lng);

			return TheatreSearchResponse.theatres(buildMapResponses(sorted));
	}

	private Optional<GeoPoint> resolveLocation(String keyword) {
		try {
			List<NaverGeocodeAddress> addresses = geocodingClient.geocode(keyword);
			if(!addresses.isEmpty()) {
				NaverGeocodeAddress first = addresses.get(0);
				return Optional.of(new GeoPoint(Double.parseDouble(first.getY()), Double.parseDouble(first.getX())));
			}
			return pickPlace(naverLocalSearchClient.search(keyword));
		} catch (Exception e) {
			log.warn("위치 검색 실패: keyword={}", keyword, e);
			throw new BusinessException(ErrorCode.GEOCODING_FAILED);
		}
	}

	private static final List<String> PLACE_CATEGORIES = List.of(
		"교통,운수", "공공,사회기관", "문화,예술", "쇼핑,유통>쇼핑복합시설");

	private boolean isPlaceCategory(String category) {
		return category != null && PLACE_CATEGORIES.stream().anyMatch(category::startsWith);
	}

	private Optional<GeoPoint> pickPlace(List<NaverLocalItem> items) {
		return items.stream()
			.filter(item -> isPlaceCategory(item.getCategory()))
			.filter(item -> item.getMapx() != null && item.getMapy() != null)
			.findFirst()
			.map(item -> new GeoPoint(toDegrees(item.getMapy()), toDegrees(item.getMapx())));
	}

	

	private double toDegrees(String value) {
		double v = Double.parseDouble(value);
		return Math.abs(v) > 180 ? v / 10_000_000.0 : v;
	}

	private record GeoPoint(double lat, double lng) {}

	// 좌표 관련 에러코드
	private void validateCoordinate(Double lat, Double lng) {
		if (lat != null && (-90 > lat || lat > 90)) {
			throw new BusinessException(ErrorCode.INVALID_COORDINATE);
		}
		if (lng != null && (-180 > lng || lng > 180)) {
			throw new BusinessException(ErrorCode.INVALID_COORDINATE);
		}
	}

	// 화면 좌표 관련 에러코드
	private void validateBounds(Double swLat, Double swLng, Double neLat, Double neLng) {
		if (swLat != null && neLat != null && swLat > neLat) {
			throw new BusinessException(ErrorCode.INVALID_BOUNDS);
		}
		if (swLng != null && neLng != null && swLng > neLng) {
			throw new BusinessException(ErrorCode.INVALID_BOUNDS);

		}
	}

	// 키워드 관련 공격자 방어 필터 적용
	private String escapeLikePattern(String keyword) {
		return keyword
				.replace("\\", "\\\\")
				.replace("%", "\\%")
				.replace("_", "\\_");
	}
}
