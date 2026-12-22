package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.notification.dto.NotificationResponse;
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
import com.google.firebase.ErrorCode;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(properties = {
		"spring.main.allow-bean-definition-overriding=true",
		"app.firebase.credentials-path=",
		"app.notification.dispatch-batch-size=2"
})
@ActiveProfiles({"local", "test"})
@ExtendWith(OutputCaptureExtension.class)
class NotificationDispatcherTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
	private static final Instant GENERATION_TIME = TODAY.atTime(10, 0).atZone(PerformanceStatus.ZONE).toInstant();

	@TestConfiguration
	static class PushTestConfig {

		@Bean
		MutableClock clock() {
			return new MutableClock(GENERATION_TIME, PerformanceStatus.ZONE);
		}

		@Bean
		@Primary
		FakePushSender fakePushSender() {
			return new FakePushSender();
		}
	}

	@Autowired
	private ReminderGenerator reminderGenerator;

	@Autowired
	private MutableClock clock;

	@Autowired
	private DeviceTokenSessionService deviceTokenSessionService;

	@Autowired
	private NotificationDispatcher notificationDispatcher;

	@MockitoBean
	private AuthService authService;

	@MockitoSpyBean
	private NotificationRepository notificationRepository;

	@Autowired
	private NotificationService notificationService;

	@Autowired
	private DeviceTokenService deviceTokenService;

	@MockitoSpyBean
	private DeviceTokenRepository deviceTokenRepository;

	@Autowired
	private WishlistRepository wishlistRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private FakePushSender sender;

	private final List<Wishlist> wishlists = new ArrayList<>();
	private final List<User> extraUsers = new ArrayList<>();
	private final List<Performance> extraPerformances = new ArrayList<>();
	private Theatre theatre;
	private Performance performance;
	private User user;
	private User otherUser;

	@BeforeEach
	void setUp() {
		moveClockTo(GENERATION_TIME.minus(Duration.ofMinutes(1)));
		sender.requests.clear();
		sender.errors = Map.of();
		sender.failingTokens = Set.of();
		sender.failure = null;
		sender.onSend = request -> {};
		user = userRepository.save(new User("push-dispatch-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("push-dispatch-other@example.com", "encoded"));
		theatre = theatreRepository.save(Theatre.builder().kopisId("FC-PUSH-DISPATCH").name("푸시 발송 테스트 극장").build());
		performance = performanceRepository.save(Performance.builder().kopisId("PF-PUSH-DISPATCH")
				.name("X").startDate(TODAY.plusDays(1)).theatre(theatre).build());
		wishlists.add(wishlistRepository.save(new Wishlist(user, performance)));
	}

	@AfterEach
	void tearDown() {
		wishlistRepository.deleteAll(wishlists);
		userRepository.deleteAll(List.of(user, otherUser));
		userRepository.deleteAll(extraUsers);
		performanceRepository.delete(performance);
		performanceRepository.deleteAll(extraPerformances);
		theatreRepository.delete(theatre);
	}

	@Test
	void S16_1_끊긴_기기는_삭제하고_다시_로그인한_기기로만_보낸다() {
		Instant oldRegistration = GENERATION_TIME.minus(Duration.ofHours(2));
		moveClockTo(oldRegistration);
		register(user, "tok-old");
		Instant newRegistration = GENERATION_TIME.minus(Duration.ofMinutes(1));
		moveClockTo(newRegistration);
		register(user, "tok-new");
		when(authService.isTokenIssuedBeforeLastLogin(user.getId(), Date.from(oldRegistration))).thenReturn(true);

		generateAtTen();

		assertThat(sender.requests).singleElement().satisfies(request ->
				assertThat(request.tokens()).containsExactly("tok-new"));
		assertThat(deviceTokenRepository.findByUserId(user.getId()))
				.extracting(DeviceToken::getToken).containsExactly("tok-new");
		verify(authService).isTokenIssuedBeforeLastLogin(user.getId(), Date.from(oldRegistration));
		verify(authService).isTokenIssuedBeforeLastLogin(user.getId(), Date.from(newRegistration));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void S16_1_판정_중_소유자나_등록_시각이_바뀐_토큰은_삭제하지_않는다(boolean ownerChanged) {
		Instant originalTime = GENERATION_TIME.minus(Duration.ofHours(2));
		moveClockTo(originalTime);
		register(user, "tok-old");
		Long tokenId = deviceTokenRepository.findByUserId(user.getId()).getFirst().getId();
		User newOwner = ownerChanged ? otherUser : user;
		Instant newTime = ownerChanged ? originalTime : GENERATION_TIME;
		when(authService.isTokenIssuedBeforeLastLogin(user.getId(), Date.from(originalTime))).thenAnswer(invocation -> {
			moveClockTo(newTime);
			register(newOwner, "tok-old");
			moveClockTo(GENERATION_TIME);
			return true;
		});

		generateAtTen();

		assertThat(sender.requests).isEmpty();
		assertThat(Stream.concat(deviceTokenRepository.findByUserId(user.getId()).stream(),
				deviceTokenRepository.findByUserId(otherUser.getId()).stream()))
				.singleElement().satisfies(token -> {
					assertThat(token.getId()).isEqualTo(tokenId);
					assertThat(token.getUser().getId()).isEqualTo(newOwner.getId());
					assertThat(token.getLastRegisteredAt()).isEqualTo(LocalDateTime.ofInstant(newTime, PerformanceStatus.ZONE));
				});
	}

	@Test
	void S16_1_끊긴_토큰_삭제가_실패해도_유효한_토큰에는_보낸다(CapturedOutput output) {
		Instant oldRegistration = GENERATION_TIME.minus(Duration.ofHours(2));
		moveClockTo(oldRegistration);
		register(user, "tok-old");
		DeviceToken oldToken = deviceTokenRepository.findByUserId(user.getId()).getFirst();
		moveClockTo(GENERATION_TIME.minus(Duration.ofMinutes(1)));
		register(user, "tok-new");
		when(authService.isTokenIssuedBeforeLastLogin(user.getId(), Date.from(oldRegistration))).thenReturn(true);
		String rawError = "삭제 예외에 포함된 토큰 tok-old";
		doThrow(new IllegalStateException(rawError)).when(deviceTokenRepository)
				.deleteIfRegistrationMatches(oldToken.getId(), user.getId(), oldToken.getLastRegisteredAt());

		generateAtTen();

		assertThat(sender.requests).singleElement().satisfies(request ->
				assertThat(request.tokens()).containsExactly("tok-new"));
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bERROR\\b.*로그인이 끊긴 기기 토큰 삭제 실패")
				.doesNotContain(rawError);
	}

	@Test
	void S16_1_앞_알림의_발송_중_소유자가_바뀐_토큰에는_뒤_알림을_보내지_않는다() {
		register(user, "tok-a");
		register(otherUser, "tok-b");
		Long firstId = saveReminder(user);
		Long secondId = saveReminder(otherUser);
		sender.onSend = request -> {
			if (request.data().get("notificationId").equals(firstId.toString())) {
				register(user, "tok-b");
			}
		};

		notificationDispatcher.dispatch(List.of(firstId, secondId));

		assertThat(sentNotificationIds()).containsExactly(firstId);
		assertThat(deviceTokenRepository.findByUserId(otherUser.getId())).isEmpty();
		assertThat(deviceTokenRepository.findByUserId(user.getId())).extracting(DeviceToken::getToken)
				.containsExactlyInAnyOrder("tok-a", "tok-b");
	}

	@Test
	void S16_3_로그인_조회가_실패한_알림은_발송하거나_토큰을_삭제하지_않는다(CapturedOutput output) {
		register(user, "tok-old", "tok-new");
		when(authService.isTokenIssuedBeforeLastLogin(eq(user.getId()), any(Date.class)))
				.thenReturn(true).thenThrow(new IllegalStateException("로그인 상태 조회 실패"));

		List<Long> ids = generateAtTen();

		assertThat(ids).containsExactly(getReminder(user).id());
		assertThat(sender.requests).isEmpty();
		assertThat(deviceTokenRepository.findByUserId(user.getId()))
				.extracting(DeviceToken::getToken).containsExactlyInAnyOrder("tok-old", "tok-new");
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bERROR\\b.*웹 푸시 대상 조회 실패")
				.contains("로그인 상태 조회 실패");
	}

	@Test
	void S16_3_로그인_조회가_세_번_연속_실패하면_남은_알림도_건너뛴다(CapturedOutput output) {
		List<Long> ids = saveFiveReminders();
		when(authService.isTokenIssuedBeforeLastLogin(anyLong(), any(Date.class)))
				.thenThrow(new IllegalStateException("로그인 상태 조회 실패"));

		notificationDispatcher.dispatch(ids);

		verify(authService, times(3)).isTokenIssuedBeforeLastLogin(anyLong(), any(Date.class));
		assertThat(sender.requests).isEmpty();
		assertThat(notificationRepository.findAllById(ids)).hasSize(5);
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bERROR\\b.*웹 푸시 발송 중단 "
				+ "\\(연속 실패: 3건, 건너뛴 알림: 2건\\)");
	}

	@Test
	void S17_알림을_사용자의_모든_토큰에_공연_정보와_함께_한_번_보낸다() {
		register(user, "tok-1", "tok-2");

		List<Long> ids = generateAtTen();

		assertThat(ids).hasSize(1);
		assertThat(sender.requests).singleElement().satisfies(request -> {
			assertThat(request.tokens()).containsExactlyInAnyOrder("tok-1", "tok-2");
			assertThat(request.title()).isEqualTo("X");
			assertThat(request.body()).isEqualTo("공연이 내일 시작해요.");
			assertThat(request.data()).isEqualTo(Map.of(
					"type", "START_REMINDER",
					"performanceId", performance.getId().toString(),
					"notificationId", ids.getFirst().toString()));
			assertThat(request.clickUrl()).isEqualTo("http://localhost:3000/detail/" + performance.getId());
		});
	}

	@Test
	void S17_1_시작과_종료_알림에_각각_대상_날짜까지의_TTL을_넣는다() {
		Performance ending = performanceRepository.save(Performance.builder().kopisId("PF-PUSH-ENDING")
				.name("Z").endDate(TODAY.plusDays(3)).theatre(theatre).build());
		extraPerformances.add(ending);
		wishlists.add(wishlistRepository.save(new Wishlist(user, ending)));
		register(user, "tok-1");

		generateAtTen();

		assertThat(sender.requests).extracting(PushSender.Request::title, PushSender.Request::ttl)
				.containsExactlyInAnyOrder(tuple("X", Duration.ofSeconds(50_400)), tuple("Z", Duration.ofSeconds(309_600)));
	}

	@Test
	void S17_1_만료된_알림은_보내지_않고_먼_날짜의_알림은_28일까지만_보관한다() {
		register(user, "tok-1");
		Notification expiredStart = notificationRepository.save(new Notification(user, performance,
				NotificationType.START_REMINDER, TODAY, "지난 시작 알림"));
		Notification expiredEnd = notificationRepository.save(new Notification(user, performance,
				NotificationType.END_REMINDER, TODAY.minusDays(1), "지난 종료 알림"));
		Notification upcoming = notificationRepository.save(new Notification(user, performance,
				NotificationType.START_REMINDER, TODAY.plusDays(30), "이후 시작 알림"));

		notificationDispatcher.dispatch(List.of(expiredStart.getId(), expiredEnd.getId(), upcoming.getId()));

		assertThat(sender.requests).singleElement().satisfies(request -> {
			assertThat(request.data()).containsEntry("notificationId", upcoming.getId().toString());
			assertThat(request.ttl()).isEqualTo(Duration.ofDays(28));
		});
	}

	@Test
	void S18_등록_해제_토큰만_삭제하고_다른_오류는_토큰을_가려_경고한다(CapturedOutput output) {
		register(user, "tok-1", "tok-dead", "tok-bad");
		sender.errors = Map.of("tok-dead", "UNREGISTERED", "tok-bad", "INVALID_ARGUMENT");

		generateAtTen();

		assertThat(deviceTokenRepository.findByUserId(user.getId()))
				.extracting(DeviceToken::getToken).containsExactlyInAnyOrder("tok-1", "tok-bad");
		assertThat(output.getAll()).containsPattern(
				"(?m)^.*\\bWARN\\b.*웹 푸시 토큰 발송 실패 .*토큰: tok-ba…, 오류 코드: INVALID_ARGUMENT");
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void S19_한_사용자의_발송_예외를_기록하고_다음_알림을_보낸다(boolean fcmFailure, CapturedOutput output) {
		register(user, "tok-a");
		register(otherUser, "tok-b");
		wishlists.add(wishlistRepository.save(new Wishlist(otherUser, performance)));
		sender.failingTokens = Set.of("tok-a");
		String fcmDetail = "FCM 멀티캐스트 요청 실패 (MessagingErrorCode: UNAVAILABLE, ErrorCode: UNAVAILABLE, HTTP 상태: 503)";
		sender.failure = fcmFailure ? new PushSendException(fcmDetail) : new IllegalStateException("발송 실패");

		List<Long> ids = generateAtTen();

		assertThat(ids).hasSize(2);
		assertThat(sender.requests).extracting(PushSender.Request::tokens)
				.containsExactly(List.of("tok-a"), List.of("tok-b"));
		NotificationResponse failed = getReminder(user);
		NotificationResponse sent = getReminder(otherUser);
		assertThat(ids).containsExactlyInAnyOrder(failed.id(), sent.id());
		assertThat(sender.requests.getLast().data()).containsEntry("notificationId", sent.id().toString());
		String expectedDetail = fcmFailure ? fcmDetail : "IllegalStateException";
		String expectedLog = "웹 푸시 발송 실패 (알림 ID: " + failed.id() + ", 사용자 ID: " + user.getId()
				+ ", 예외: " + expectedDetail + ")";
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bERROR\\b.*" + Pattern.quote(expectedLog));
	}

	@Test
	void S19_2_묶음을_넘어_세_번_연속_실패하면_발송을_멈추고_알림은_모두_남긴다(CapturedOutput output) {
		List<Long> ids = saveFiveReminders();
		sender.failingTokens = Set.of("tok-batch-1", "tok-batch-2", "tok-batch-3", "tok-batch-4", "tok-batch-5");
		sender.failure = new PushSendException("UNAVAILABLE");

		notificationDispatcher.dispatch(ids);

		assertThat(sentNotificationIds()).containsExactlyElementsOf(ids.subList(0, 3));
		assertThat(notificationRepository.findAllById(ids)).extracting(Notification::getId)
				.containsExactlyInAnyOrderElementsOf(ids);
		assertThat(output.getAll().lines().filter(line -> line.contains("웹 푸시 발송 중단")).toList())
				.singleElement().satisfies(line ->
						assertThat(line).contains("ERROR", "연속 실패: 3건, 건너뛴 알림: 2건"));

		sender.failingTokens = Set.of();
		notificationDispatcher.dispatch(ids.subList(3, 5));

		assertThat(sentNotificationIds()).containsExactlyElementsOf(ids);
	}

	@ParameterizedTest
	@CsvSource(value = {"UNAVAILABLE, UNAVAILABLE, 503", "NULL, PERMISSION_DENIED, 403",
			"NULL, DEADLINE_EXCEEDED, NULL"}, nullValues = "NULL")
	void S19_2_FCM_서비스_실패_응답도_세_번이면_발송을_멈춘다(
			MessagingErrorCode code, ErrorCode baseCode, Integer status, CapturedOutput output)
			throws FirebaseMessagingException {
		List<Long> ids = saveFiveReminders();
		FirebaseMessaging messaging = mock(FirebaseMessaging.class);
		BatchResponse failure = FcmPushSenderTest.batchWith(FcmPushSenderTest.failedResponse(code, baseCode, status));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(failure);
		NotificationDispatcher dispatcher = new NotificationDispatcher(notificationRepository, deviceTokenRepository,
				deviceTokenSessionService, new FcmPushSender(messaging), clock, "https://example.com", 2);

		dispatcher.dispatch(ids);

		verify(messaging, times(3)).sendEachForMulticast(any(MulticastMessage.class));
		assertThat(notificationRepository.findAllById(ids)).extracting(Notification::getId)
				.containsExactlyInAnyOrderElementsOf(ids);
		assertThat(output.getAll().lines().filter(line -> line.contains("웹 푸시 발송 중단")).toList())
				.singleElement().satisfies(line ->
						assertThat(line).contains("ERROR", "연속 실패: 3건, 건너뛴 알림: 2건"));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void S19_2_정상_반환은_토큰별_오류가_있어도_연속_실패를_초기화한다(boolean tokenError) {
		List<Long> ids = saveFiveReminders();
		sender.failingTokens = Set.of("tok-batch-1", "tok-batch-2", "tok-batch-4", "tok-batch-5");
		sender.failure = new IllegalStateException("발송 실패");
		if (tokenError) {
			sender.errors = Map.of("tok-batch-3", "UNREGISTERED");
		}

		notificationDispatcher.dispatch(ids);

		assertThat(sentNotificationIds()).containsExactlyElementsOf(ids);
		if (tokenError) {
			assertThat(deviceTokenRepository.findByUserId(extraUsers.get(2).getId())).isEmpty();
		}
	}

	@Test
	void S20_토큰이_없으면_알림함에만_생성된다() {
		List<Long> ids = generateAtTen();

		assertThat(ids).containsExactly(getReminder(user).id());
		assertThat(sender.requests).isEmpty();
	}

	@Test
	void 알림을_두_건씩_조회해_알림_다섯_건을_모두_발송한다() {
		List<Long> ids = saveFiveReminders();
		doThrow(new IllegalStateException("알림 조회 크기 초과")).when(notificationRepository)
				.findForDispatch(argThat(batch -> batch.size() > 2));

		notificationDispatcher.dispatch(ids);

		assertThat(sentNotificationIds()).containsExactlyInAnyOrderElementsOf(ids);
	}

	@Test
	void 첫_묶음_조회가_실패해도_다음_묶음의_알림을_발송한다(CapturedOutput output) {
		List<Long> ids = saveFiveReminders();
		doThrow(new IllegalStateException("첫 묶음 조회 실패")).when(notificationRepository)
				.findForDispatch(ids.subList(0, 2));

		notificationDispatcher.dispatch(ids);

		assertThat(sentNotificationIds()).containsExactlyInAnyOrderElementsOf(ids.subList(2, 5));
		assertThat(output.getAll())
				.containsPattern("(?m)^.*\\bERROR\\b.*웹 푸시 대상 조회 실패 \\(알림 2건\\)")
				.contains("java.lang.IllegalStateException: 첫 묶음 조회 실패");
	}

	@Test
	void 등록_해제_토큰을_두_건씩_나눠_모두_삭제한다() {
		register(user, "tok-1", "tok-2", "tok-3", "tok-4", "tok-5");
		sender.errors = Map.of("tok-1", "UNREGISTERED", "tok-2", "UNREGISTERED", "tok-3", "UNREGISTERED",
				"tok-4", "UNREGISTERED", "tok-5", "UNREGISTERED");
		Long id = saveReminder(user);
		doThrow(new IllegalStateException("토큰 삭제 크기 초과")).when(deviceTokenRepository)
				.deleteByTokens(argThat(batch -> batch.size() > 2));

		notificationDispatcher.dispatch(List.of(id));

		assertThat(sentNotificationIds()).containsExactly(id);
		assertThat(deviceTokenRepository.findByUserId(user.getId())).isEmpty();
	}

	private List<Long> saveFiveReminders() {
		List<Long> ids = new ArrayList<>();
		for (int index = 1; index <= 5; index++) {
			User owner = userRepository.save(new User("push-batch-" + index + "@example.com", "encoded"));
			extraUsers.add(owner);
			register(owner, "tok-batch-" + index);
			ids.add(saveReminder(owner));
		}
		return ids;
	}

	private Long saveReminder(User owner) {
		return notificationRepository.save(new Notification(owner, performance, NotificationType.START_REMINDER,
				performance.getStartDate(), "공연이 내일 시작해요.")).getId();
	}

	private List<Long> sentNotificationIds() {
		return sender.requests.stream().map(request -> Long.valueOf(request.data().get("notificationId"))).toList();
	}

	private List<Long> generateAtTen() {
		moveClockTo(GENERATION_TIME);
		return reminderGenerator.generate();
	}

	private void moveClockTo(Instant time) {
		clock.advance(Duration.between(clock.instant(), time));
	}

	private void register(User owner, String... tokens) {
		for (String token : tokens) {
			deviceTokenService.register(owner.getId(), token);
		}
	}

	private NotificationResponse getReminder(User owner) {
		List<NotificationResponse> notifications = notificationService.getNotifications(owner.getId());
		assertThat(notifications).hasSize(1);
		NotificationResponse notification = notifications.getFirst();
		assertThat(notification.type()).isEqualTo(NotificationType.START_REMINDER);
		assertThat(notification.performanceId()).isEqualTo(performance.getId());
		return notification;
	}

	static class FakePushSender implements PushSender {

		private final List<Request> requests = new ArrayList<>();
		private Map<String, String> errors = Map.of();
		private Set<String> failingTokens = Set.of();
		private RuntimeException failure;
		private Consumer<Request> onSend = request -> {};

		@Override
		public List<Result> send(Request request) {
			requests.add(request);
			onSend.accept(request);
			if (request.tokens().stream().anyMatch(failingTokens::contains)) {
				throw failure;
			}
			return request.tokens().stream().map(token -> new Result(token, errors.get(token))).toList();
		}
	}
}
