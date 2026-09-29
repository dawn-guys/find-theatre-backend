package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.common.response.SliceResponse;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.dawnguys.findtheatre.wishlist.dto.WishlistCalendarResponse;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WishlistService {

	public static final int DEFAULT_PAGE_SIZE = 20;
	public static final int MAX_PAGE_SIZE = 50;

	// "2026-9"나 "2026-13"을 조용히 받아주지 않도록 STRICT로 쓴다(yyyy 대신 uuuu가 필요하다).
	private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("uuuu-MM")
			.withResolverStyle(ResolverStyle.STRICT);

	private final WishlistRepository wishlistRepository;
	private final PerformanceRepository performanceRepository;
	private final UserRepository userRepository;
	private final Clock clock;

	/**
	 * 방금 만든 찜을 찜 목록과 같은 모양으로 돌려준다. 공연은 위에서 이미 읽었고 찜한 시각은 저장된
	 * 엔티티에 있으므로 추가 조회가 없다. 프론트는 이 응답을 목록에 그대로 끼워 넣어 재조회를 생략한다.
	 */
	@Transactional
	public WishlistItemResponse addWishlist(Long userId, Long performanceId) {
		// 종료된 공연도 새로 찜할 수 있다(지난 공연 기록용). 기간으로 막지 않는다.
		Performance performance = performanceRepository.findById(performanceId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PERFORMANCE_NOT_FOUND));
		if (wishlistRepository.existsByUserIdAndPerformanceId(userId, performanceId)) {
			throw new BusinessException(ErrorCode.WISHLIST_ALREADY_EXISTS);
		}
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		Wishlist wishlist;
		try {
			wishlist = wishlistRepository.saveAndFlush(new Wishlist(user, performance));
		} catch (DataIntegrityViolationException e) {
			// exists 확인과 저장 사이에 같은 요청이 동시에 들어오면(더블 탭) UNIQUE 제약에 걸린다.
			throw new BusinessException(ErrorCode.WISHLIST_ALREADY_EXISTS);
		}
		return WishlistItemResponse.of(performance, wishlist.getCreatedAt(), PerformanceStatus.today(clock));
	}

	/** 종료된 공연도 찜 취소는 가능하다(찜 페이지에서 지난 공연의 하트를 끌 수 있어야 한다). */
	@Transactional
	public void removeWishlist(Long userId, Long performanceId) {
		Wishlist wishlist = wishlistRepository.findByUserIdAndPerformanceId(userId, performanceId)
				.orElseThrow(() -> removeFailure(performanceId));
		wishlistRepository.delete(wishlist);
	}

	/**
	 * 찜이 없는 이유를 나눠서 알려준다. 프론트가 낙관적 업데이트를 되돌릴지 판단하려면 "이미 찜이
	 * 없음"(원하는 상태 달성, 되돌리지 않음)과 "공연 자체가 없음"(에러, 되돌림)을 구분해야 한다.
	 * 공연 존재 확인은 찜을 못 찾은 경우에만 하므로 성공 경로에는 추가 쿼리가 없다.
	 */
	private BusinessException removeFailure(Long performanceId) {
		if (performanceRepository.existsById(performanceId)) {
			return new BusinessException(ErrorCode.WISHLIST_NOT_FOUND);
		}
		return new BusinessException(ErrorCode.PERFORMANCE_NOT_FOUND);
	}

	@Transactional(readOnly = true)
	public SliceResponse<WishlistItemResponse> getWishlists(Long userId, int page, int size) {
		validatePaging(page, size);

		LocalDate today = PerformanceStatus.today(clock);
		Slice<WishlistItemResponse> slice = wishlistRepository
				.findWishlistItems(userId, today, PageRequest.of(page, size))
				.map(projection -> WishlistItemResponse.of(projection, today));
		return SliceResponse.from(slice);
	}

	@Transactional(readOnly = true)
	public List<WishlistCalendarResponse> getWishlistCalendar(Long userId, String month) {
		YearMonth yearMonth = parseMonth(month);
		return wishlistRepository
				.findWishlistCalendarItems(userId, yearMonth.atDay(1), yearMonth.atEndOfMonth())
				.stream()
				.map(WishlistCalendarResponse::from)
				.toList();
	}

	private void validatePaging(int page, int size) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_PAGE);
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			throw new BusinessException(ErrorCode.INVALID_PAGE_SIZE);
		}
	}

	/**
	 * yyyy-MM만 받는다. @DateTimeFormat으로 YearMonth를 바인딩하면 형식 오류가
	 * TypeMismatchException으로 뭉쳐져 "파라미터 값이 올바르지 않습니다" 수준의 메시지만 나가므로,
	 * 문자열로 받아 직접 파싱해서 무엇이 틀렸는지 알려준다.
	 */
	private YearMonth parseMonth(String month) {
		try {
			return YearMonth.parse(month, MONTH_FORMAT);
		} catch (DateTimeParseException e) {
			throw new BusinessException(ErrorCode.INVALID_MONTH_FORMAT);
		}
	}
}
