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
                return performanceRepository.findAll(pageable)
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
                return performanceRepository.findAll(spec, pageable)
                                .map(PerformanceListResponse::from);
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

        // 같은 이름의 구/군이 여러 시/도에 걸쳐 존재해서(예: "중구"가 서울/대구/부산에 다 있음),
        // 시/도 없이 구/군만 넘어오면 의도치 않게 전국의 동명 구/군이 다 검색된다.
        // 이를 막기 위해 구/군을 지정했다면 시/도도 반드시 같이 지정하도록 강제한다.
        private void validateDistrictRequiresArea(PerformanceSearchCondition condition) {
                boolean hasDistricts = condition.districts() != null && !condition.districts().isEmpty();
                boolean hasAreas = condition.areas() != null && !condition.areas().isEmpty();

                if (hasDistricts && !hasAreas) {
                        throw new BusinessException(ErrorCode.DISTRICT_REQUIRES_AREA);
                }
        }
}