package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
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
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
@ExtendWith(OutputCaptureExtension.class)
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
	private MutableClock clock;

	@Autowired
	private NotificationService notificationService;

	@Autowired
	private NotificationSettingService notificationSettingService;

	@MockitoSpyBean
	private NotificationDispatcher notificationDispatcher;

	@MockitoSpyBean
	private ReminderWriter reminderWriter;

	@Autowired
	private NotificationRepository notificationRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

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
		moveClockTo(NOW.minusMinutes(1));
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

		List<Long> createdIds = generateAt(NOW);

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
		wish(user, performance(null, TOMORROW, null, false));
		wish(user, performance(null, TODAY, IN_THREE_DAYS, false));
		wish(user, starting);
		wish(user, ending);

		List<Long> createdIds = generateAt(NOW);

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

		List<Long> createdIds = generateAt(NOW);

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

		List<Long> createdIds = generateAt(NOW);

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.END_REMINDER,
						ending.getId(), "Z", "공연이 12월 23일에 끝나요.", false, NOW));
	}

	@Test
	void S12_오픈런이나_종료일이_없는_공연에는_종료_알림이_생기지_않는다() {
		wish(user, performance("오픈런 공연", TODAY.minusDays(2), IN_THREE_DAYS, true));
		wish(user, performance("종료일 없는 공연", TODAY.minusDays(2), null, false));

		assertThat(generateAt(NOW)).isEmpty();
		assertThat(notificationService.getNotifications(user.getId())).isEmpty();
	}

	@Test
	void S12_1_종료_알림은_시작일이_오늘이거나_없는_공연에만_생긴다() {
		Performance notStarted = performance("W", IN_THREE_DAYS, IN_THREE_DAYS, false);
		Performance startingToday = performance("V", TODAY, IN_THREE_DAYS, false);
		Performance unknownStart = performance("U", null, IN_THREE_DAYS, false);
		for (Performance performance : List.of(notStarted, startingToday, unknownStart)) {
			wish(user, performance);
		}

		List<Long> createdIds = generateAt(NOW);

		List<NotificationResponse> saved = notificationService.getNotifications(user.getId());
		assertThat(saved).extracting(NotificationResponse::performanceId, NotificationResponse::type)
				.containsExactlyInAnyOrder(
						tuple(startingToday.getId(), NotificationType.END_REMINDER),
						tuple(unknownStart.getId(), NotificationType.END_REMINDER));
		assertThat(createdIds).containsExactlyInAnyOrderElementsOf(saved.stream().map(NotificationResponse::id).toList());
	}

	@Test
	void S13_같은_날_다시_실행하면_기존_알림_한_개가_남고_새_ID를_전달하지_않는다() {
		Performance startsTomorrow = performance("X", TOMORROW, null, false);
		wish(user, startsTomorrow);
		wish(user, performance("Y", TODAY.plusDays(2), null, false));
		List<Long> firstIds = generateAt(NOW);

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
	void S13_1_종료일이_바뀌면_새_알림을_만들고_같은_날에는_중복_생성하지_않는다() {
		Performance ending = performance("Z", TODAY.minusDays(2), IN_THREE_DAYS, false);
		wish(user, ending);
		List<Long> firstIds = generateAt(NOW);
		assertThat(firstIds).hasSize(1);
		NotificationResponse first = new NotificationResponse(firstIds.getFirst(), NotificationType.END_REMINDER,
				ending.getId(), "Z", "공연이 12월 23일에 끝나요.", false, NOW);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(first);

		LocalDate extendedDate = LocalDate.of(2027, 1, 31);
		ReflectionTestUtils.setField(ending, "endDate", extendedDate);
		performanceRepository.save(ending);
		LocalDateTime secondRun = LocalDateTime.of(2027, 1, 28, 10, 0);
		moveClockTo(secondRun);

		List<Long> secondIds = reminderGenerator.generate();
		List<Long> repeatedIds = reminderGenerator.generate();

		assertThat(secondIds).hasSize(1);
		assertThat(repeatedIds).isEmpty();
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(secondIds.getFirst(), NotificationType.END_REMINDER,
						ending.getId(), "Z", "공연이 1월 31일에 끝나요.", false, secondRun),
				first);
		assertThat(notificationRepository.findAllById(List.of(firstIds.getFirst(), secondIds.getFirst())))
				.extracting(Notification::getTargetDate).containsExactlyInAnyOrder(IN_THREE_DAYS, extendedDate);
		var dispatchOrder = inOrder(notificationDispatcher);
		dispatchOrder.verify(notificationDispatcher).dispatch(firstIds);
		dispatchOrder.verify(notificationDispatcher).dispatch(secondIds);
		dispatchOrder.verify(notificationDispatcher).dispatch(List.of());
		dispatchOrder.verifyNoMoreInteractions();
	}

	@ParameterizedTest
	@EnumSource(NotificationType.class)
	void S13_2_오후에_보충_생성해도_10시_전에_찜한_공연만_대상이다(NotificationType type) {
		boolean starts = type == NotificationType.START_REMINDER;
		LocalDate startDate = starts ? TOMORROW : TODAY;
		LocalDate endDate = starts ? null : IN_THREE_DAYS;
		Performance beforeCutoff = performance("09시 59분에 찜한 공연", startDate, endDate, false);
		moveClockTo(NOW.minusMinutes(1));
		wish(user, beforeCutoff);
		moveClockTo(NOW);
		wish(user, performance("10시에 찜한 공연", startDate, endDate, false));
		moveClockTo(TODAY.atTime(12, 0));
		wish(user, performance("12시에 찜한 공연", startDate, endDate, false));

		LocalDateTime afternoon = TODAY.atTime(15, 0);
		List<Long> createdIds = generateAt(afternoon);

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).singleElement().satisfies(notification -> {
			assertThat(notification.id()).isEqualTo(createdIds.getFirst());
			assertThat(notification.type()).isEqualTo(type);
			assertThat(notification.performanceId()).isEqualTo(beforeCutoff.getId());
			assertThat(notification.createdAt()).isEqualTo(afternoon.atZone(PerformanceStatus.ZONE).toOffsetDateTime());
		});
	}

	@Test
	void 시작_알림_저장이_한_번_실패하면_재시도해_알림을_저장하고_경고를_남긴다(CapturedOutput output) {
		Performance starting = performance("X", TOMORROW, null, false);
		wish(user, starting);
		doThrow(new DataIntegrityViolationException("첫 시작 알림 저장 실패")).doCallRealMethod()
				.when(reminderWriter).insertStartReminders(TOMORROW, NotificationMessages.START_REMINDER, NOW, NOW);

		List<Long> createdIds = generateAt(NOW);

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.START_REMINDER,
						starting.getId(), "X", "공연이 내일 시작해요.", false, NOW));
		verify(reminderWriter, times(2)).insertStartReminders(TOMORROW, NotificationMessages.START_REMINDER, NOW, NOW);
		verify(notificationDispatcher).dispatch(createdIds);
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bWARN\\b.*공연 알림 생성 재시도 \\(종류: START_REMINDER\\)");
	}

	@Test
	void 시작_알림_저장이_두_번_실패해도_종료_알림을_커밋한다(CapturedOutput output) {
		wish(user, performance("X", TOMORROW, null, false));
		Performance ending = performance("Z", TODAY.minusDays(2), IN_THREE_DAYS, false);
		wish(user, ending);
		doThrow(new DataIntegrityViolationException("시작 알림 저장 실패")).when(reminderWriter)
				.insertStartReminders(TOMORROW, NotificationMessages.START_REMINDER, NOW, NOW);

		List<Long> createdIds = generateAt(NOW);

		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.END_REMINDER,
						ending.getId(), "Z", "공연이 12월 23일에 끝나요.", false, NOW));
		verify(reminderWriter, times(2)).insertStartReminders(TOMORROW, NotificationMessages.START_REMINDER, NOW, NOW);
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bERROR\\b.*공연 알림 생성 실패 \\(종류: START_REMINDER\\)");
	}

	@Test
	void 알림_저장_직전에_사용자_탈퇴가_커밋되면_남은_사용자의_알림을_저장한다() {
		Performance starting = performance("X", TOMORROW, null, false);
		wish(user, starting);
		Wishlist departingWish = wishlistRepository.save(new Wishlist(otherUser, starting));
		wishlists.add(departingWish);
		TransactionTemplate withdrawal = new TransactionTemplate(transactionManager);
		withdrawal.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		doAnswer(invocation -> {
			withdrawal.executeWithoutResult(status -> {
				// 테스트 스키마에서는 찜 외래키가 연쇄 삭제를 하지 않으므로 찜을 먼저 제거한다.
				wishlistRepository.delete(departingWish);
				wishlistRepository.flush();
				userRepository.delete(otherUser);
			});
			return invocation.callRealMethod();
		}).when(reminderWriter).insertStartReminders(TOMORROW, NotificationMessages.START_REMINDER, NOW, NOW);

		List<Long> createdIds = generateAt(NOW);

		assertThat(userRepository.findById(otherUser.getId())).isEmpty();
		assertThat(notificationService.getNotifications(otherUser.getId())).isEmpty();
		assertThat(createdIds).hasSize(1);
		assertThat(notificationService.getNotifications(user.getId())).containsExactly(
				new NotificationResponse(createdIds.getFirst(), NotificationType.START_REMINDER,
						starting.getId(), "X", "공연이 내일 시작해요.", false, NOW));
		verify(reminderWriter).insertStartReminders(TOMORROW, NotificationMessages.START_REMINDER, NOW, NOW);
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

	private List<Long> generateAt(LocalDateTime time) {
		moveClockTo(time);
		return reminderGenerator.generate();
	}

	private void moveClockTo(LocalDateTime time) {
		clock.advance(Duration.between(clock.instant(), time.atZone(PerformanceStatus.ZONE).toInstant()));
	}
}
