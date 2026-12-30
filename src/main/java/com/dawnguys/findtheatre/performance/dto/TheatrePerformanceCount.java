package com.dawnguys.findtheatre.performance.dto;

/**
 * 극장별 공연 수 집계용 projection. 공연 엔티티를 읽지 않고 극장 id와 개수만 select 한다.
 * 생성자 시그니처가 PerformanceRepository.countNotEndedByTheatreIds의 JPQL constructor expression과 1:1로 맞아야 한다.
 */
public record TheatrePerformanceCount(Long theatreId, Long performanceCount) {
}
