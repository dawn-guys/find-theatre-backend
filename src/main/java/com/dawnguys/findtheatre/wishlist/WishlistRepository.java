package com.dawnguys.findtheatre.wishlist;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistRepository extends JpaRepository<Wishlist, Long> {

	boolean existsByUserIdAndPerformanceId(Long userId, Long performanceId);

	Optional<Wishlist> findByUserIdAndPerformanceId(Long userId, Long performanceId);

	@Query("""
			select w from Wishlist w
			join fetch w.performance p
			join fetch p.theatre
			where w.user.id = :userId
			order by p.startDate asc, p.id asc
			""")
	List<Wishlist> findAllWithPerformance(@Param("userId") Long userId);

	/**
	 * 공연 기간이 [from, to]와 하루라도 겹치는 찜 목록. 날짜 하나로 조회할 때는 from = to로 넘긴다.
	 */
	@Query("""
			select w from Wishlist w
			join fetch w.performance p
			join fetch p.theatre
			where w.user.id = :userId
			and p.startDate <= :to
			and p.endDate >= :from
			order by p.startDate asc, p.id asc
			""")
	List<Wishlist> findAllWithPerformanceOverlapping(@Param("userId") Long userId, @Param("from") LocalDate from,
			@Param("to") LocalDate to);
}
