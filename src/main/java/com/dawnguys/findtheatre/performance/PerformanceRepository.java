package com.dawnguys.findtheatre.performance;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PerformanceRepository extends JpaRepository<Performance, Long>, JpaSpecificationExecutor<Performance> {

    boolean existsByKopisId(String kopisId);

    List<Performance> findByTheatreId(Long theatreId);

    List<Performance> findByTheatreIdIn(List<Long> theatreIds);
}
