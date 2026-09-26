package com.dawnguys.findtheatre.performance;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

public interface PerformanceRepository extends JpaRepository<Performance, Long>, JpaSpecificationExecutor<Performance> {

    boolean existsByKopisId(String kopisId);

    List<Performance> findByTheatreId(Long theatreId);

    List<Performance> findByTheatreIdIn(List<Long> theatreIds);


    // 공연 티케팅사이트를 가지고옴. 티케팅사이트가 없어도 공연정보는 가지고 옴.
    @Query("SELECT p FROM Performance p LEFT JOIN FETCH p.ticketingSites WHERE p.theatre.id = :theatreId")
    List<Performance> findByTheatreIdWithTicketingSites(@Param("theatreId") Long theatreId);

    @Query("""
        SELECT DISTINCT p.theatre.id FROM Performance p
        WHERE UPPER(function('REPLACE', p.name, ' ', '')) LIKE UPPER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
        """)
    List<Long> findDistinctTheatreIdByNameContaining(@Param("keyword") String keyword);
}
