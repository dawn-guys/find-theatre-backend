package com.dawnguys.findtheatre.wishlist.dto;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.LocalDate;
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
}
