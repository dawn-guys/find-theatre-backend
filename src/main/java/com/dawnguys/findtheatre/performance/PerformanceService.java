package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.dto.PerformanceListResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import com.dawnguys.findtheatre.wishlist.WishlistRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PerformanceService {

	private final PerformanceRepository performanceRepository;
	private final WishlistRepository wishlistRepository;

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

	public Page<PerformanceListResponse> searchPerformances(PerformanceSearchCondition condition, Pageable pageable) {
		Specification<Performance> spec = PerformanceSpecification.from(condition);
		return performanceRepository.findAll(spec, pageable)
				.map(PerformanceListResponse::from);
	}
}