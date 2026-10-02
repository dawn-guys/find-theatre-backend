package com.dawnguys.findtheatre.wishlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemProjection;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WishlistServiceTest {

	private static final Long USER_ID = 1L;
	private static final Long PERFORMANCE_ID = 10L;
	private static final LocalDate TODAY = LocalDate.of(2026, 9, 28);

	@Mock
	private WishlistRepository wishlistRepository;

	@Mock
	private PerformanceRepository performanceRepository;

	@Mock
	private UserRepository userRepository;

	// "오늘"을 2026-09-28(KST)로 고정한다. 시계는 목이 아니라 실제 고정 시계라 직접 넣는다.
	private final Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(PerformanceStatus.ZONE).toInstant(),
			PerformanceStatus.ZONE);

	private WishlistService wishlistService;

	@BeforeEach
	void setUp() {
		wishlistService = new WishlistService(wishlistRepository, performanceRepository, userRepository, clock);
	}

	@Test
	void 이미_찜한_공연을_다시_찜하면_409다() {
		// given
		when(performanceRepository.findById(PERFORMANCE_ID)).thenReturn(Optional.of(performance()));
		when(wishlistRepository.existsByUserIdAndPerformanceId(USER_ID, PERFORMANCE_ID)).thenReturn(true);

		// when & then
		assertThatThrownBy(() -> wishlistService.addWishlist(USER_ID, PERFORMANCE_ID))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.WISHLIST_ALREADY_EXISTS);
		verify(wishlistRepository, never()).saveAndFlush(any());
	}

	@Test
	void 동시_요청으로_유니크_제약에_걸려도_409로_바꾼다() {
		// given: exists 확인은 통과했지만 저장 시점에 다른 요청이 먼저 넣은 경우(더블 탭).
		when(performanceRepository.findById(PERFORMANCE_ID)).thenReturn(Optional.of(performance()));
		when(wishlistRepository.existsByUserIdAndPerformanceId(USER_ID, PERFORMANCE_ID)).thenReturn(false);
		when(userRepository.findById(USER_ID)).thenReturn(Optional.of(new User("a@example.com", "encoded")));
		when(wishlistRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk"));

		// when & then
		assertThatThrownBy(() -> wishlistService.addWishlist(USER_ID, PERFORMANCE_ID))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.WISHLIST_ALREADY_EXISTS);
	}

	@Test
	void 없는_공연을_찜하면_404다() {
		// given
		when(performanceRepository.findById(PERFORMANCE_ID)).thenReturn(Optional.empty());

		// when & then
		assertThatThrownBy(() -> wishlistService.addWishlist(USER_ID, PERFORMANCE_ID))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.PERFORMANCE_NOT_FOUND);
	}

	@Test
	void 찜하지_않은_공연을_취소하면_404_WISHLIST_NOT_FOUND다() {
		// given: 공연은 있지만 찜한 적이 없다.
		when(wishlistRepository.findByUserIdAndPerformanceId(USER_ID, PERFORMANCE_ID)).thenReturn(Optional.empty());
		when(performanceRepository.existsById(PERFORMANCE_ID)).thenReturn(true);

		// when & then
		assertThatThrownBy(() -> wishlistService.removeWishlist(USER_ID, PERFORMANCE_ID))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.WISHLIST_NOT_FOUND);
	}

	@Test
	void 없는_공연의_찜을_취소하면_404_PERFORMANCE_NOT_FOUND다() {
		// given: 프론트가 낙관적 업데이트를 되돌려야 하는 경우라 위와 구분해야 한다.
		when(wishlistRepository.findByUserIdAndPerformanceId(USER_ID, PERFORMANCE_ID)).thenReturn(Optional.empty());
		when(performanceRepository.existsById(PERFORMANCE_ID)).thenReturn(false);

		// when & then
		assertThatThrownBy(() -> wishlistService.removeWishlist(USER_ID, PERFORMANCE_ID))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.PERFORMANCE_NOT_FOUND);
	}

	@Test
	void 찜을_추가하면_방금_만든_찜_항목을_돌려준다() {
		// given: 프론트가 재조회 없이 목록에 끼워 넣을 수 있어야 한다.
		Performance performance = performance(TODAY.minusDays(1), TODAY.plusDays(1));
		when(performanceRepository.findById(PERFORMANCE_ID)).thenReturn(Optional.of(performance));
		when(wishlistRepository.existsByUserIdAndPerformanceId(USER_ID, PERFORMANCE_ID)).thenReturn(false);
		when(userRepository.findById(USER_ID)).thenReturn(Optional.of(new User("a@example.com", "encoded")));
		when(wishlistRepository.saveAndFlush(any())).thenAnswer(invocation -> {
			Wishlist saved = invocation.getArgument(0);
			// 실제로는 JPA 감사가 넣는 값이다.
			ReflectionTestUtils.setField(saved, "createdAt", LocalDateTime.of(2026, 9, 28, 10, 0));
			return saved;
		});

		// when
		WishlistItemResponse response = wishlistService.addWishlist(USER_ID, PERFORMANCE_ID);

		// then
		assertThat(response.performanceId()).isEqualTo(PERFORMANCE_ID);
		assertThat(response.status()).isEqualTo(PerformanceStatus.ONGOING);
		assertThat(response.isWished()).isTrue();
		assertThat(response.wishedAt()).isEqualTo(
				LocalDateTime.of(2026, 9, 28, 10, 0).atZone(PerformanceStatus.ZONE).toOffsetDateTime());
	}

	@Test
	void 종료된_공연도_찜을_취소할_수_있다() {
		// given: 찜 페이지에서 지난 공연의 하트를 끌 수 있어야 한다.
		Wishlist wishlist = new Wishlist(new User("a@example.com", "encoded"),
				performance(TODAY.minusDays(30), TODAY.minusDays(1)));
		when(wishlistRepository.findByUserIdAndPerformanceId(USER_ID, PERFORMANCE_ID))
				.thenReturn(Optional.of(wishlist));

		// when
		wishlistService.removeWishlist(USER_ID, PERFORMANCE_ID);

		// then
		verify(wishlistRepository).delete(wishlist);
	}

	@Test
	void 찜_목록은_오늘_날짜로_상태를_계산해_내려준다() {
		// given
		Slice<WishlistItemProjection> slice = new SliceImpl<>(List.of(
				projection("공연중", TODAY.minusDays(1), TODAY.plusDays(1), false),
				projection("공연예정", TODAY.plusDays(1), TODAY.plusDays(2), false),
				projection("종료", TODAY.minusDays(2), TODAY.minusDays(1), false),
				projection("오픈런", TODAY.minusDays(2), TODAY.plusDays(30), true),
				// 종료일이 지난 오픈런은 KOPIS 갱신이 안 된 것일 뿐 실제로는 끝난 공연이다.
				projection("종료일_지난_오픈런", TODAY.minusDays(2), TODAY.minusDays(1), true)),
				PageRequest.of(0, 20), false);
		when(wishlistRepository.findWishlistItems(eq(USER_ID), eq(TODAY), any(Pageable.class))).thenReturn(slice);

		// when
		var response = wishlistService.getWishlists(USER_ID, 0, 20);

		// then
		assertThat(response.content()).extracting(item -> item.status().name())
				.containsExactly("ONGOING", "UPCOMING", "ENDED", "ONGOING", "ENDED");
		assertThat(response.content()).extracting(item -> item.isWished()).containsOnly(true);
		assertThat(response.page()).isZero();
		assertThat(response.size()).isEqualTo(20);
		assertThat(response.hasNext()).isFalse();
	}

	@Test
	void size가_50을_넘으면_400이다() {
		assertThatThrownBy(() -> wishlistService.getWishlists(USER_ID, 0, 51))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.INVALID_PAGE_SIZE);
	}

	@Test
	void page가_음수면_400이다() {
		assertThatThrownBy(() -> wishlistService.getWishlists(USER_ID, -1, 20))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.INVALID_PAGE);
	}

	@Test
	void month_형식이_yyyy_MM이_아니면_400이다() {
		// given: 한 자리 월, 없는 월, 날짜까지 붙인 값, 빈 값 모두 거른다.
		for (String month : List.of("2026-9", "2026-13", "2026-09-01", "202609", "")) {
			assertThatThrownBy(() -> wishlistService.getWishlistCalendar(USER_ID, month))
					.isInstanceOf(BusinessException.class)
					.extracting(e -> ((BusinessException) e).getErrorCode())
					.isEqualTo(ErrorCode.INVALID_MONTH_FORMAT);
		}
	}

	@Test
	void 캘린더는_그_달의_첫날과_마지막날로_조회한다() {
		// given
		when(wishlistRepository.findWishlistCalendarItems(USER_ID, LocalDate.of(2026, 2, 1),
				LocalDate.of(2026, 2, 28))).thenReturn(List.of());

		// when
		wishlistService.getWishlistCalendar(USER_ID, "2026-02");

		// then
		verify(wishlistRepository).findWishlistCalendarItems(USER_ID, LocalDate.of(2026, 2, 1),
				LocalDate.of(2026, 2, 28));
	}

	private WishlistItemProjection projection(String name, LocalDate startDate, LocalDate endDate, boolean openRun) {
		return new WishlistItemProjection(PERFORMANCE_ID, name, "poster.jpg", "연극", startDate, endDate, openRun,
				LocalDateTime.of(2026, 9, 28, 10, 0));
	}

	private Performance performance() {
		return performance(TODAY, TODAY.plusDays(1));
	}

	private Performance performance(LocalDate startDate, LocalDate endDate) {
		Performance performance = Performance.builder()
				.kopisId("PF1")
				.name("공연")
				.startDate(startDate)
				.endDate(endDate)
				.build();
		ReflectionTestUtils.setField(performance, "id", PERFORMANCE_ID);
		return performance;
	}
}
