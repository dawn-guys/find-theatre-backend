package com.dawnguys.findtheatre.wishlist.dto;

import com.dawnguys.findtheatre.common.util.KstTime;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * 찜 목록(찜 페이지) 한 줄. isWished는 항상 true지만, 공연 상세와 같은 키로 하트 상태를 읽을 수
 * 있도록 내려준다.
 */
public record WishlistItemResponse(
		Long performanceId,
		String name,
		String posterUrl,
		String genre,
		PerformanceStatus status,
		LocalDate startDate,
		LocalDate endDate,
		OffsetDateTime wishedAt,
		boolean isWished) {

	public static WishlistItemResponse of(WishlistItemProjection projection, LocalDate today) {
		return new WishlistItemResponse(
				projection.performanceId(),
				projection.name(),
				projection.posterUrl(),
				projection.genre(),
				PerformanceStatus.of(projection.startDate(), projection.endDate(), projection.isOpenRun(), today),
				projection.startDate(),
				projection.endDate(),
				projection.wishedAt(),
				true);
	}

	/**
	 * 찜 추가 응답용. 방금 저장한 찜을 찜 목록과 같은 모양으로 돌려주면, 프론트가 status나 wishedAt을
	 * 지어내지 않고 목록에 그대로 끼워 넣을 수 있다.
	 *
	 * @param wishedAt 저장된 찜의 createdAt(KST 벽시계). 오프셋은 여기서 붙인다.
	 */
	public static WishlistItemResponse of(Performance performance, LocalDateTime wishedAt, LocalDate today) {
		return new WishlistItemResponse(
				performance.getId(),
				performance.getName(),
				performance.getPosterUrl(),
				performance.getGenre(),
				PerformanceStatus.of(performance.getStartDate(), performance.getEndDate(),
						Boolean.TRUE.equals(performance.getOpenRun()), today),
				performance.getStartDate(),
				performance.getEndDate(),
				KstTime.toOffsetDateTime(wishedAt),
				true);
	}
}
