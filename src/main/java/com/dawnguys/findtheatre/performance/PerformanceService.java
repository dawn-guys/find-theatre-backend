package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.dto.AreaResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceListResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import com.dawnguys.findtheatre.wishlist.WishlistRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PerformanceService {

        private static final int POPULAR_PERFORMANCE_COUNT = 5;

        private final PerformanceRepository performanceRepository;
        private final WishlistRepository wishlistRepository;
        private final TheatreRepository theatreRepository;

        @Transactional(readOnly = true)
        public Page<PerformanceListResponse> getPerformances(Pageable pageable) {
                return performanceRepository.findAllExcludingEnded(PerformanceStatus.today(), pageable)
                                .map(PerformanceListResponse::from);
        }

        /**
         * @param userId 로그인 사용자 id. 비로그인이면 null이고 isWished는 false.
         */
        @Transactional(readOnly = true)
        public PerformanceResponse getPerformance(Long id, Long userId) {
                Performance performance = performanceRepository.findById(id)
                                .orElseThrow(() -> new BusinessException(ErrorCode.PERFORMANCE_NOT_FOUND));
                boolean isWished = userId != null && wishlistRepository.existsByUserIdAndPerformanceId(userId, id);
                return PerformanceResponse.of(performance, isWished);
        }

        @Transactional(readOnly = true)
        public Page<PerformanceListResponse> searchPerformances(PerformanceSearchCondition condition,
                        Pageable pageable) {
                validateDistrictRequiresArea(condition);
                Specification<Performance> spec = PerformanceSpecification.from(condition);

                // 테이블 전체를 읽지 않도록 인덱스에서 이 페이지의 id를 먼저 찾고, 그 공연만 읽는다.
                Page<Long> ids = performanceRepository.findBy(spec,
                                query -> query.as(PerformanceRepository.PerformanceId.class).project("id").page(pageable))
                                .map(PerformanceRepository.PerformanceId::getId);
                Map<Long, Performance> performances = performanceRepository.findAllWithTheatreByIdIn(ids.getContent())
                                .stream()
                                .collect(Collectors.toMap(Performance::getId, Function.identity()));

                return ids.map(id -> PerformanceListResponse.from(performances.get(id)));
        }

        @Transactional(readOnly = true)
        public List<PerformanceListResponse> getPopularPerformances() {
                return performanceRepository
                                .findOrderByWishlistCountDesc(PerformanceStatus.today(),
                                                PageRequest.of(0, POPULAR_PERFORMANCE_COUNT))
                                .stream()
                                .map(PerformanceListResponse::from)
                                .toList();
        }

        @Transactional(readOnly = true)
        public List<AreaResponse> getAreas() {
                Map<String, List<String>> grouped = new LinkedHashMap<>();

                for (TheatreRepository.SidoGugun row : theatreRepository.findDistinctSidoGugun()) {
                        List<String> districts = grouped.computeIfAbsent(row.getSido(), sido -> new ArrayList<>());
                        String gugun = row.getGugun();
                        if (gugun != null && !gugun.isBlank()) {
                                districts.add(gugun);
                        }
                }

                return grouped.entrySet().stream()
                                .map(entry -> new AreaResponse(entry.getKey(), entry.getValue()))
                                .toList();
        }

        private void validateDistrictRequiresArea(PerformanceSearchCondition condition) {
                boolean hasDistricts = condition.districts() != null && !condition.districts().isEmpty();
                boolean hasAreas = condition.areas() != null && !condition.areas().isEmpty();

                if (hasDistricts && !hasAreas) {
                        throw new BusinessException(ErrorCode.DISTRICT_REQUIRES_AREA);
                }
        }
}