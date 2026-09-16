package com.dawnguys.findtheatre.performance;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PerformanceRepository extends JpaRepository<Performance, Long> {

    boolean existsByKopisId(String kopisId);

    List<Performance> findByTheatreId(Long theatreId);
}
