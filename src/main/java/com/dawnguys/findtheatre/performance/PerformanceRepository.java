package com.dawnguys.findtheatre.performance;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PerformanceRepository extends JpaRepository<Performance, Long>, JpaSpecificationExecutor<Performance> {

    boolean existsByKopisId(String kopisId);

    Optional<Performance> findByKopisId(String kopisId);

    /** 공연 기간이 [startDate, endDate]와 하루라도 겹치는 공연의 KOPIS ID. 기간이 비어 있는 공연은 제외된다. */
    @Query("select p.kopisId from Performance p where p.startDate <= :endDate and p.endDate >= :startDate")
    List<String> findKopisIdsOverlapping(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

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

    /**
     * 종료되지 않은(openRun이거나 종료일이 오늘 이후이거나 종료일이 null인) 공연 중, 찜을 1개 이상 받은 공연만 대상으로
     * 찜 개수 desc, 동점이면 시작일 빠른 순. 인기 있는 공연 순위(TOP N)에 쓴다.
     */
    @Query("""
            SELECT p FROM Performance p
            LEFT JOIN Wishlist w ON w.performance = p
            WHERE COALESCE(p.openRun, false) = true OR p.endDate >= :today OR p.endDate IS NULL
            GROUP BY p
            HAVING COUNT(w) > 0
            ORDER BY COUNT(w) DESC, p.startDate ASC
            """)
    List<Performance> findOrderByWishlistCountDesc(@Param("today") LocalDate today, Pageable pageable);
}