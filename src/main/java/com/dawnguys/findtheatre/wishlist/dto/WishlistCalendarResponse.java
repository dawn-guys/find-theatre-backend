package com.dawnguys.findtheatre.wishlist.dto;

import com.dawnguys.findtheatre.performance.ShowDays;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 찜 캘린더 한 칸에 놓일 공연. 날짜별 그룹핑은 프론트가 하고, 서버는 "최근에 찜한 것이 먼저" 순서만
 * 보장한다.
 *
 * <p>showDays는 공연 기간 중 실제로 공연하는 요일(MONDAY~SUNDAY)이고, showsOnHolidays는 공휴일에도
 * 공연하는지다. 프론트는 startDate~endDate 중 요일이 showDays에 있거나, 공휴일이면서 showsOnHolidays인
 * 날에 공연을 놓는다. showDays가 null이면 공연하는 날을 알 수 없으므로 기간 전체에 놓는다.
 */
public record WishlistCalendarResponse(
		Long performanceId,
		String name,
		String theatreName,
		String posterUrl,
		String genre,
		LocalDate startDate,
		LocalDate endDate,
		List<DayOfWeek> showDays,
		boolean showsOnHolidays,
		OffsetDateTime wishedAt,
		boolean isWished) {

	public static WishlistCalendarResponse from(WishlistCalendarProjection projection) {
		ShowDays showDays = ShowDays.parse(projection.showTimeGuidance());
		return new WishlistCalendarResponse(
				projection.performanceId(),
				projection.name(),
				projection.theatreName(),
				projection.posterUrl(),
				projection.genre(),
				projection.startDate(),
				projection.endDate(),
				showDays != null ? showDays.days() : null,
				showDays != null && showDays.holidays(),
				projection.wishedAt(),
				true);
	}
}
