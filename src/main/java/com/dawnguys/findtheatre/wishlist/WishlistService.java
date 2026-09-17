package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.dawnguys.findtheatre.wishlist.dto.WishlistResponse;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WishlistService {

	private final WishlistRepository wishlistRepository;
	private final PerformanceRepository performanceRepository;
	private final UserRepository userRepository;

	@Transactional
	public void addWishlist(Long userId, Long performanceId) {
		Performance performance = performanceRepository.findById(performanceId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PERFORMANCE_NOT_FOUND));
		if (wishlistRepository.existsByUserIdAndPerformanceId(userId, performanceId)) {
			throw new BusinessException(ErrorCode.WISHLIST_ALREADY_EXISTS);
		}
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		try {
			wishlistRepository.saveAndFlush(new Wishlist(user, performance));
		} catch (DataIntegrityViolationException e) {
			// exists 확인과 저장 사이에 같은 요청이 동시에 들어오면 UNIQUE 제약에 걸린다.
			throw new BusinessException(ErrorCode.WISHLIST_ALREADY_EXISTS);
		}
	}

	@Transactional
	public void removeWishlist(Long userId, Long performanceId) {
		Wishlist wishlist = wishlistRepository.findByUserIdAndPerformanceId(userId, performanceId)
				.orElseThrow(() -> new BusinessException(ErrorCode.WISHLIST_NOT_FOUND));
		wishlistRepository.delete(wishlist);
	}

	@Transactional(readOnly = true)
	public List<WishlistResponse> getWishlists(Long userId, YearMonth month, LocalDate date) {
		if (month != null && date != null) {
			throw new BusinessException(ErrorCode.WISHLIST_PERIOD_CONFLICT);
		}

		List<Wishlist> wishlists;
		if (month != null) {
			wishlists = wishlistRepository.findAllWithPerformanceOverlapping(userId, month.atDay(1),
					month.atEndOfMonth());
		} else if (date != null) {
			wishlists = wishlistRepository.findAllWithPerformanceOverlapping(userId, date, date);
		} else {
			wishlists = wishlistRepository.findAllWithPerformance(userId);
		}

		LocalDate today = PerformanceStatus.today();
		return wishlists.stream()
				.map(wishlist -> WishlistResponse.of(wishlist.getPerformance(), today))
				.toList();
	}
}
