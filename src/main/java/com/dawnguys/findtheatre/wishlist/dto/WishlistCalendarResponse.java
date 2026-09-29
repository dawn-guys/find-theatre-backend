package com.dawnguys.findtheatre.wishlist.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 찜 캘린더 한 칸에 놓일 공연. 날짜별 그룹핑은 프론트가 하고, 서버는 "최근에 찜한 것이 먼저" 순서만
 * 보장한다.
 */
public record WishlistCalendarResponse(
		Long performanceId,
		String name,
		String theatreName,
		String posterUrl,
		String genre,
		LocalDate startDate,
		LocalDate endDate,
		OffsetDateTime wishedAt,
		boolean isWished) {

	public static WishlistCalendarResponse from(WishlistCalendarProjection projection) {
		return new WishlistCalendarResponse(
				projection.performanceId(),
				projection.name(),
				projection.theatreName(),
				projection.posterUrl(),
				projection.genre(),
				projection.startDate(),
				projection.endDate(),
				projection.wishedAt(),
				true);
	}
}
