package com.dawnguys.findtheatre.wishlist;

import static org.assertj.core.api.Assertions.assertThat;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.support.MutableClock;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.dawnguys.findtheatre.wishlist.dto.WishlistCalendarProjection;
import com.dawnguys.findtheatre.wishlist.dto.WishlistItemProjection;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.test.context.ActiveProfiles;

/**
 * 테스트 전용 DB에서 정렬·기간 조건을 검증한다. 만든 데이터는 테스트가 직접 지운다.
 *
 * <p>찜한 시각은 JPA 감사(@CreatedDate)가 넣으므로, 시계 빈을 고정 시계로 바꿔 저장할 때마다
 * 찜한 시각을 원하는 만큼 벌린다.
 */
@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
class WishlistRepositoryTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 9, 28);
	private static final LocalDateTime FIRST_WISHED_AT = TODAY.atTime(10, 0);

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		Clock clock() {
			return new MutableClock(
					FIRST_WISHED_AT.atZone(PerformanceStatus.ZONE).toInstant(), PerformanceStatus.ZONE);
		}
	}

	@Autowired
	private WishlistRepository wishlistRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private Clock clock;

	private Theatre theatre;
	private User user;
	private User otherUser;
	private final List<Performance> performances = new ArrayList<>();
	private final List<Wishlist> wishlists = new ArrayList<>();

	@BeforeEach
	void setUp() {
		theatre = theatreRepository.save(Theatre.builder().kopisId("FC-WISH-TEST").name("찜테스트극장").build());
		user = userRepository.save(new User("wish-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("wish-other@example.com", "encoded"));
	}

	@AfterEach
	void tearDown() {
		wishlistRepository.deleteAll(wishlists);
		performanceRepository.deleteAll(performances);
		theatreRepository.delete(theatre);
		userRepository.deleteAll(List.of(user, otherUser));
	}

	@Test
	void 찜_목록은_종료되지_않은_공연_먼저_그_안에서는_최근_찜순으로_정렬된다() {
		// given: 찜한 순서는 종료 -> 예정 -> 공연중. 결과는 (예정·공연중 최신 찜순) -> (종료)여야 한다.
		wish(user, performance("PF-ENDED", TODAY.minusDays(30), TODAY.minusDays(1), false));
		wish(user, performance("PF-UPCOMING", TODAY.plusDays(10), TODAY.plusDays(20), false));
		wish(user, performance("PF-ONGOING", TODAY.minusDays(5), TODAY.plusDays(5), false));

		// when
		Slice<WishlistItemProjection> slice = wishlistRepository.findWishlistItems(user.getId(), TODAY,
				PageRequest.of(0, 10));

		// then
		assertThat(slice.getContent()).extracting(WishlistItemProjection::name)
				.containsExactly("PF-ONGOING", "PF-UPCOMING", "PF-ENDED");
		assertThat(slice.hasNext()).isFalse();
	}

	@Test
	void 오픈런_공연도_종료일이_지났으면_종료_그룹으로_밀린다() {
		// given: 종료일이 지난 오픈런은 KOPIS 갱신이 안 된 것일 뿐 실제로는 끝난 공연이다(PerformanceStatus.isEnded).
		// 종료일이 미래인 오픈런은 공연 중으로 남는다.
		wish(user, performance("PF-ONGOING", TODAY.minusDays(5), TODAY.plusDays(5), false));
		wish(user, performance("PF-OPENRUN-PAST", TODAY.minusDays(100), TODAY.minusDays(10), true));
		wish(user, performance("PF-OPENRUN-FUTURE", TODAY.minusDays(100), TODAY.plusDays(100), true));

		// when
		Slice<WishlistItemProjection> slice = wishlistRepository.findWishlistItems(user.getId(), TODAY,
				PageRequest.of(0, 10));

		// then: 응답 status(ENDED)와 정렬 그룹이 어긋나지 않아야 한다.
		assertThat(slice.getContent()).extracting(WishlistItemProjection::name)
				.containsExactly("PF-OPENRUN-FUTURE", "PF-ONGOING", "PF-OPENRUN-PAST");
	}

	@Test
	void 찜_목록은_다음_페이지_존재만_알려주고_다른_사용자의_찜은_섞이지_않는다() {
		// given
		wish(user, performance("PF-1", TODAY, TODAY.plusDays(1), false));
		wish(user, performance("PF-2", TODAY, TODAY.plusDays(1), false));
		wish(otherUser, performance("PF-OTHERS", TODAY, TODAY.plusDays(1), false));

		// when
		Slice<WishlistItemProjection> firstPage = wishlistRepository.findWishlistItems(user.getId(), TODAY,
				PageRequest.of(0, 1));
		Slice<WishlistItemProjection> secondPage = wishlistRepository.findWishlistItems(user.getId(), TODAY,
				PageRequest.of(1, 1));

		// then
		assertThat(firstPage.hasNext()).isTrue();
		assertThat(firstPage.getContent()).extracting(WishlistItemProjection::name).containsExactly("PF-2");
		assertThat(secondPage.hasNext()).isFalse();
		assertThat(secondPage.getContent()).extracting(WishlistItemProjection::name).containsExactly("PF-1");
	}

	@Test
	void 캘린더는_공연_기간이_그_달에_걸치는_찜만_최근_찜순으로_반환한다() {
		// given: 조회 대상은 2026-10
		LocalDate monthStart = LocalDate.of(2026, 10, 1);
		LocalDate monthEnd = LocalDate.of(2026, 10, 31);
		wish(user, performance("PF-COVERS", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31), false));
		wish(user, performance("PF-ENDS-ON-FIRST", LocalDate.of(2026, 9, 1), monthStart, false));
		wish(user, performance("PF-STARTS-ON-LAST", monthEnd, LocalDate.of(2026, 11, 30), false));
		wish(user, performance("PF-OPEN-ENDED", LocalDate.of(2026, 9, 1), null, true));
		wish(user, performance("PF-ENDS-BEFORE", LocalDate.of(2026, 9, 1), monthStart.minusDays(1), false));
		wish(user, performance("PF-STARTS-AFTER", monthEnd.plusDays(1), LocalDate.of(2026, 11, 30), false));
		wish(otherUser, performance("PF-OTHERS", LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 6), false));

		// when
		List<WishlistCalendarProjection> items = wishlistRepository.findWishlistCalendarItems(user.getId(), monthStart,
				monthEnd);

		// then: 나중에 찜한 것이 먼저 온다.
		assertThat(items).extracting(WishlistCalendarProjection::name)
				.containsExactly("PF-OPEN-ENDED", "PF-STARTS-ON-LAST", "PF-ENDS-ON-FIRST", "PF-COVERS");
		assertThat(items).extracting(WishlistCalendarProjection::theatreName).containsOnly("찜테스트극장");
		assertThat(items).extracting(WishlistCalendarProjection::genre).containsOnly("연극");
	}

	@Test
	void 찜한_시각은_시계가_주는_KST_벽시계로_기록된다() {
		// given
		Wishlist wishlist = wish(user, performance("PF-TIME", TODAY, TODAY.plusDays(1), false));

		// then: wish()가 저장한 뒤에 시계를 옮기므로, 첫 저장은 시계를 맞춘 시각 그대로다.
		assertThat(wishlist.getCreatedAt()).isEqualTo(FIRST_WISHED_AT);
	}

	private Performance performance(String name, LocalDate startDate, LocalDate endDate, boolean openRun) {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId("PF-WISH-" + name)
				.name(name)
				.genre("연극")
				.posterUrl("https://poster.example/" + name + ".jpg")
				.startDate(startDate)
				.endDate(endDate)
				.openRun(openRun)
				.theatre(theatre)
				.build());
		performances.add(performance);
		return performance;
	}

	/** 저장할 때마다 시계를 1분 앞으로 옮겨, 찜한 시각이 저장 순서대로 벌어지게 한다. */
	private Wishlist wish(User owner, Performance performance) {
		Wishlist wishlist = wishlistRepository.saveAndFlush(new Wishlist(owner, performance));
		wishlists.add(wishlist);
		((MutableClock) clock).advance(Duration.ofMinutes(1));
		return wishlist;
	}
}
