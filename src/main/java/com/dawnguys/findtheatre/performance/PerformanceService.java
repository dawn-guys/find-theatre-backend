package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.dto.PerformanceListResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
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

	public Page<PerformanceListResponse> getPerformances(Pageable pageable) {
		return performanceRepository.findAll(pageable)
				.map(PerformanceListResponse::from);
	}

	@Transactional(readOnly = true)
	public PerformanceResponse getPerformance(Long id) {
		Performance performance = performanceRepository.findById(id)
				.orElseThrow(() -> new BusinessException(ErrorCode.PERFORMANCE_NOT_FOUND));
		return PerformanceResponse.from(performance);
	}

	public Page<PerformanceListResponse> searchPerformances(PerformanceSearchCondition condition, Pageable pageable) {
		Specification<Performance> spec = PerformanceSpecification.from(condition);
		return performanceRepository.findAll(spec, pageable)
				.map(PerformanceListResponse::from);
	}
}