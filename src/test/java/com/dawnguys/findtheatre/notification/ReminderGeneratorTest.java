package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;

import com.dawnguys.findtheatre.notification.dto.NotificationResponse;
import com.dawnguys.findtheatre.notification.dto.NotificationSettingRequest;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.support.MutableClock;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.dawnguys.findtheatre.wishlist.Wishlist;
import com.dawnguys.findtheatre.wishlist.WishlistRepository;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
class ReminderGeneratorTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
	private static final LocalDateTime NOW = TODAY.atTime(10, 0);
	private static final LocalDate TOMORROW = TODAY.plusDays(1);
	private static final LocalDate IN_THREE_DAYS = TODAY.plusDays(3);

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		MutableClock clock() {
			return new MutableClock(NOW.atZone(PerformanceStatus.ZONE).toInstant(), PerformanceStatus.ZONE);
		}
	}

	@Autowired
	private ReminderGenerator reminderGenerator;

	@Autowired
	private NotificationService notificationService;

	@Autowired
	private NotificationSettingService notificationSettingService;

	@MockitoSpyBean
	private NotificationDispatcher notificationDispatcher;

	@MockitoSpyBean
	private NotificationRepository notificationRepository;

	@Autowired
	private WishlistRepository wishlistRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	private final List<Performance> performances = new ArrayList<>();
	private final List<Wishlist> wishlists = new ArrayList<>();
	private Theatre theatre;
	private User user;
	private User otherUser;

	@BeforeEach
	void setUp() {
		theatre = theatreRepository.save(Theatre.builder().kopisId("FC-REMINDER-TEST").name("알림 생성 테스트 극장").build());
		user = userRepository.save(new User("reminder-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("reminder-other@example.com", "encoded"));
	}

	@AfterEach
	void tearDown() {
		wishlistRepository.deleteAll(wishlists);
		userRepository.deleteAll(List.of(user, otherUser));
		performanceRepository.deleteAll(performances);
		theatreRepository.delete(theatre);
	}

	@Test
	void S9_내일_시작하는_찜한_공연의_알림을_커밋한_뒤_전달한다() {
		Performance startsTomorrow = performance("X", TOMORROW, null, false);
		wish(user, startsTomorrow);
		wish(user, performance("Y", TODAY.plusDays(2), null, false));
		performance("찜하지 않은 공연", TOMORROW, null, false);
		doAnswer(invocation -> {
			List<Long> ids = invocation.getArgument(0);
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			assertThat(notificationRepository.findAllById(ids)).hasSize(1);
			return invocation.callRealMethod();
		}).when(notificationDispatcher).dispatch(anyList());

		List<Long> createdIds = reminderGenerator.generate();

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.START_REMINDER,
						startsTomorrow.getId(), "X", "공연이 내일 시작해요.", false, NOW));
		assertThat(notificationService.getNotifications(otherUser.getId())).isEmpty();
		verify(notificationDispatcher).dispatch(createdIds);
	}

	@Test
	void S9_공연명이_없는_후보가_있어도_공연명이_있는_시작과_종료_알림을_만든다() {
		Performance starting = performance("X", TOMORROW, null, false);
		Performance ending = performance("Z", TODAY.minusDays(2), IN_THREE_DAYS, false);
		wish(user, performance(null, TOMORROW, IN_THREE_DAYS, false));
		wish(user, starting);
		wish(user, ending);

		List<Long> createdIds = reminderGenerator.generate();

		List<NotificationResponse> saved = notificationService.getNotifications(user.getId());
		assertThat(saved)
				.extracting(NotificationResponse::performanceId, NotificationResponse::type,
						NotificationResponse::performanceName)
				.containsExactlyInAnyOrder(
						tuple(starting.getId(), NotificationType.START_REMINDER, "X"),
						tuple(ending.getId(), NotificationType.END_REMINDER, "Z"));
		assertThat(createdIds).containsExactlyInAnyOrderElementsOf(saved.stream().map(NotificationResponse::id).toList());
	}

	@Test
	void S10_시작과_종료_알림은_각각_설정을_켠_사용자에게만_생긴다() {
		notificationSettingService.updateSettings(user.getId(), new NotificationSettingRequest(false, true));
		notificationSettingService.updateSettings(otherUser.getId(), new NotificationSettingRequest(true, false));
		Performance starting = performance("X", TOMORROW, null, false);
		Performance ending = performance("Z", TODAY.minusDays(2), IN_THREE_DAYS, false);
		for (User owner : List.of(user, otherUser)) {
			wish(owner, starting);
			wish(owner, ending);
		}

		List<Long> createdIds = reminderGenerator.generate();

		assertThat(notificationService.getNotifications(user.getId())).singleElement().satisfies(notification -> {
			assertThat(notification.performanceId()).isEqualTo(ending.getId());
			assertThat(notification.type()).isEqualTo(NotificationType.END_REMINDER);
			assertThat(createdIds).contains(notification.id());
		});
		assertThat(notificationService.getNotifications(otherUser.getId())).singleElement().satisfies(notification -> {
			assertThat(notification.performanceId()).isEqualTo(starting.getId());
			assertThat(notification.type()).isEqualTo(NotificationType.START_REMINDER);
			assertThat(createdIds).contains(notification.id());
		});
		assertThat(createdIds).hasSize(2);
	}

	@Test
	void S11_사흘_뒤_끝나는_찜한_공연의_종료_알림을_만든다() {
		Performance ending = performance("Z", TODAY.minusDays(2), IN_THREE_DAYS, false);
		wish(user, ending);

		List<Long> createdIds = reminderGenerator.generate();

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.END_REMINDER,
						ending.getId(), "Z", "공연이 12월 23일에 끝나요.", false, NOW));
	}

	@Test
	void S12_오픈런이나_종료일이_없는_공연에는_종료_알림이_생기지_않는다() {
		wish(user, performance("오픈런 공연", TODAY.minusDays(2), IN_THREE_DAYS, true));
		wish(user, performance("종료일 없는 공연", TODAY.minusDays(2), null, false));

		assertThat(reminderGenerator.generate()).isEmpty();
		assertThat(notificationService.getNotifications(user.getId())).isEmpty();
	}

	@Test
	void S13_같은_날_다시_실행하면_기존_알림_한_개가_남고_새_ID를_전달하지_않는다() {
		Performance startsTomorrow = performance("X", TOMORROW, null, false);
		wish(user, startsTomorrow);
		wish(user, performance("Y", TODAY.plusDays(2), null, false));
		List<Long> firstIds = reminderGenerator.generate();

		List<Long> secondIds = reminderGenerator.generate();

		assertThat(firstIds).hasSize(1);
		assertThat(secondIds).isEmpty();
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(firstIds.getFirst(), NotificationType.START_REMINDER,
						startsTomorrow.getId(), "X", "공연이 내일 시작해요.", false, NOW));
		var dispatchOrder = inOrder(notificationDispatcher);
		dispatchOrder.verify(notificationDispatcher).dispatch(firstIds);
		dispatchOrder.verify(notificationDispatcher).dispatch(List.of());
		dispatchOrder.verifyNoMoreInteractions();
	}

	@Test
	void 시작_알림_대상_조회에_실패해도_종료_알림을_커밋한다() {
		wish(user, performance("X", TOMORROW, null, false));
		Performance ending = performance("Z", TODAY.minusDays(2), IN_THREE_DAYS, false);
		wish(user, ending);
		doThrow(new IllegalStateException("시작 알림 대상 조회 실패")).when(notificationRepository)
				.findStartReminderCandidates(TOMORROW);

		List<Long> createdIds = reminderGenerator.generate();

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.END_REMINDER,
						ending.getId(), "Z", "공연이 12월 23일에 끝나요.", false, NOW));
	}

	private Performance performance(String name, LocalDate startDate, LocalDate endDate, boolean openRun) {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId("PF-REMINDER-TEST-" + performances.size())
				.name(name)
				.startDate(startDate)
				.endDate(endDate)
				.openRun(openRun)
				.theatre(theatre)
				.build());
		performances.add(performance);
		return performance;
	}

	private void wish(User owner, Performance performance) {
		wishlists.add(wishlistRepository.save(new Wishlist(owner, performance)));
	}
}
