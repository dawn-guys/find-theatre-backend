package com.dawnguys.findtheatre.performance;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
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
        List<String> findKopisIdsOverlapping(@Param("startDate") LocalDate startDate,
                        @Param("endDate") LocalDate endDate);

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

        /**
         * 공연 목록 조회(GET /api/performances) 기본 정렬. 정렬 조건 없이 findAll(pageable)만 쓰면
         * DB 저장 순서(대략 등록 순)로 나와, 이미 종료된 공연이 화면 맨 앞에 보이는 문제가 있었다.
         * 종료되지 않은 공연(진행중/예정)을 먼저, 그 안에서는 시작일이 빠른 순으로 보여준다.
         * 종료된 공연은 뒤로 밀릴 뿐 목록에서 완전히 제외되지는 않는다.
         *
         * ⚠️ 이 쿼리의 "종료" 판단(endDate < today)은 PerformanceStatus.isEnded()와 반드시 같은
         * 기준을 유지해야 한다. 종료 기준이 바뀌면(예: 유예기간 추가) 두 곳 다 함께 수정할 것.
         */
        @Query("""
                        SELECT p FROM Performance p
                        ORDER BY CASE WHEN p.endDate IS NOT NULL AND p.endDate < :today THEN 1 ELSE 0 END ASC,
                                 p.startDate ASC,
                                 p.id ASC
                        """)
        Page<Performance> findAllOrderByStatus(@Param("today") LocalDate today, Pageable pageable);
}