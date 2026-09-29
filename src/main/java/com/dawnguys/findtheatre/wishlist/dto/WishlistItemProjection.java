package com.dawnguys.findtheatre.wishlist.dto;

import com.dawnguys.findtheatre.common.util.KstTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * 찜 목록 조회용 projection. 공연 엔티티를 통째로 읽지 않고 필요한 컬럼만 select 한다.
 * 생성자 시그니처가 WishlistRepository의 JPQL constructor expression과 1:1로 맞아야 한다.
 */
public record WishlistItemProjection(
		Long performanceId,
		String name,
		String posterUrl,
		String genre,
		LocalDate startDate,
		LocalDate endDate,
		Boolean openRun,
		LocalDateTime createdAt) {

	/** open_run은 NULL인 행이 있다(KOPIS 적재 데이터). NULL은 오픈런이 아닌 것으로 본다. */
	public boolean isOpenRun() {
		return Boolean.TRUE.equals(openRun);
	}

	public OffsetDateTime wishedAt() {
		return KstTime.toOffsetDateTime(createdAt);
	}
}
