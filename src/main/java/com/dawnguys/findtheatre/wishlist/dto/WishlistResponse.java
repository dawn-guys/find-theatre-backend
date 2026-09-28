package com.dawnguys.findtheatre.wishlist.dto;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.LocalDate;

public record WishlistResponse(
		Long performanceId,
		String posterUrl,
		String name,
		PerformanceStatus status,
		String theatreName,
		LocalDate startDate,
		LocalDate endDate) {
	public static WishlistResponse of(Performance performance, LocalDate today) {
		return new WishlistResponse(
				performance.getId(),
				performance.getPosterUrl(),
				performance.getName(),
				PerformanceStatus.of(performance.getStartDate(), performance.getEndDate(),
						Boolean.TRUE.equals(performance.getOpenRun()), today),
				performance.getTheatre().getName(),
				performance.getStartDate(),
				performance.getEndDate());
	}
}
