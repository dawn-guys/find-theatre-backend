package com.dawnguys.findtheatre.wishlist.dto;

import com.dawnguys.findtheatre.common.util.KstTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * 찜 캘린더 조회용 projection. 생성자 시그니처가 WishlistRepository의 JPQL constructor
 * expression과 1:1로 맞아야 한다.
 */
public record WishlistCalendarProjection(
		Long performanceId,
		String name,
		String theatreName,
		String posterUrl,
		String genre,
		LocalDate startDate,
		LocalDate endDate,
		String showTimeGuidance,
		LocalDateTime createdAt) {

	public OffsetDateTime wishedAt() {
		return KstTime.toOffsetDateTime(createdAt);
	}
}
