package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.wishlist.dto.WishlistCalendarProjection;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemProjection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistRepository extends JpaRepository<Wishlist, Long> {

	boolean existsByUserIdAndPerformanceId(Long userId, Long performanceId);

	Optional<Wishlist> findByUserIdAndPerformanceId(Long userId, Long performanceId);

	/**
	 * 주어진 공연 중 이 사용자가 찜한 것만 골라낸다. 공연 목록 응답의 isWished를 채울 때, 공연마다
	 * exists를 호출하면 N+1이 되므로 id를 모아 한 번에 조회한다.
	 */
	@Query("select w.performance.id from Wishlist w where w.user.id = :userId and w.performance.id in :performanceIds")
	List<Long> findWishedPerformanceIds(@Param("userId") Long userId,
			@Param("performanceIds") List<Long> performanceIds);

	/**
	 * 찜 목록. 종료되지 않은 공연(공연 중 + 공연 예정)이 먼저, 종료된 공연이 나중이고, 그룹 안에서는
	 * 최근에 찜한 순이다. 같은 시각에 찜한 행이 있어도 페이지 경계가 흔들리지 않게 찜 id를 tie-breaker로 둔다.
	 *
	 * <p>종료 판정은 PerformanceStatus.isEnded, PerformanceRepository.findAllOrderByStatus와 같은 규칙이다
	 * (종료일이 지났으면 오픈런이어도 종료, 종료일이 없으면 종료가 아니다).
	 * 한쪽만 바꾸면 정렬 그룹과 응답의 status가 어긋나므로 항상 같이 고친다.
	 *
	 * <p>count 쿼리를 내지 않도록 Slice로 받는다(무한 스크롤은 총 개수를 쓰지 않는다).
	 */
	@Query("""
			select new com.dawnguys.findtheatre.wishlist.dto.WishlistItemProjection(
					p.id, p.name, p.posterUrl, p.genre, p.startDate, p.endDate, p.openRun, w.createdAt)
			from Wishlist w
			join w.performance p
			where w.user.id = :userId
			order by case
					when p.endDate is not null and p.endDate < :today then 1 else 0 end asc,
				w.createdAt desc,
				w.id desc
			""")
	Slice<WishlistItemProjection> findWishlistItems(@Param("userId") Long userId, @Param("today") LocalDate today,
			Pageable pageable);

	/**
	 * 찜 캘린더. 공연 기간이 [monthStart, monthEnd]와 하루라도 겹치는 찜만 가져온다.
	 * 각 날짜 칸에서 나중에 찜한 공연이 위에 오도록 최근 찜순으로 정렬해 내려주고, 날짜별 그룹핑은 프론트가 한다.
	 *
	 * <p>시작일이 없는 공연은 캘린더에 놓을 자리가 없어 제외된다.
	 */
	@Query("""
			select new com.dawnguys.findtheatre.wishlist.dto.WishlistCalendarProjection(
					p.id, p.name, t.name, p.posterUrl, p.genre, p.startDate, p.endDate, p.showTimeGuidance, w.createdAt)
			from Wishlist w
			join w.performance p
			join p.theatre t
			where w.user.id = :userId
			and p.startDate <= :monthEnd
			and (p.endDate is null or p.endDate >= :monthStart)
			order by w.createdAt desc, w.id desc
			""")
	List<WishlistCalendarProjection> findWishlistCalendarItems(@Param("userId") Long userId,
			@Param("monthStart") LocalDate monthStart, @Param("monthEnd") LocalDate monthEnd);
}
