package com.dawnguys.findtheatre.performance;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PerformanceRepository extends JpaRepository<Performance, Long> {

    boolean existsByKopisId(String kopisId);
}
