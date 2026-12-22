package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.support.MutableClock;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest(properties = {
		"spring.main.allow-bean-definition-overriding=true",
		"app.notification.token-cleanup-page-size=1"
})
@ActiveProfiles({"local", "test"})
@ExtendWith(OutputCaptureExtension.class)
class NotificationCleanupServiceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 3, 30);

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		MutableClock clock() {
			return new MutableClock(NOW.atZone(PerformanceStatus.ZONE).toInstant(), PerformanceStatus.ZONE);
		}
	}

	@Autowired
	private MutableClock clock;

	@Autowired
	private NotificationCleanupService notificationCleanupService;

	@MockitoBean
	private AuthService authService;

	@MockitoSpyBean
	private NotificationRepository notificationRepository;

	@MockitoSpyBean
	private DeviceTokenRepository deviceTokenRepository;

	@Autowired
	private DeviceTokenService deviceTokenService;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	private final List<Performance> performances = new ArrayList<>();
	private User user;
	private Theatre theatre;

	@BeforeEach
	void setUp() {
		moveClockTo(NOW);
		user = userRepository.save(new User("notification-cleanup@example.com", "encoded"));
		theatre = theatreRepository.save(Theatre.builder().kopisId("FC-NOTIFICATION-CLEANUP")
				.name("알림 정리 테스트 극장").build());
	}

	@AfterEach
	void tearDown() {
		userRepository.delete(user);
		performanceRepository.deleteAll(performances);
		theatreRepository.delete(theatre);
	}

	@Test
	void S16_2_정리에서_토큰을_한_건씩_읽고_로그인이_끊긴_토큰만_삭제한다() {
		LocalDateTime oldRegistration = NOW.minusHours(2);
		moveClockTo(oldRegistration);
		deviceTokenService.register(user.getId(), "tok-old");
		LocalDateTime newRegistration = NOW.minusHours(1);
		moveClockTo(newRegistration);
		deviceTokenService.register(user.getId(), "tok-new");
		moveClockTo(NOW);
		when(authService.isTokenIssuedBeforeLastLogin(user.getId(), kstDate(oldRegistration))).thenAnswer(invocation -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			return true;
		});

		notificationCleanupService.deleteExpiredNotifications();

		assertThat(deviceTokenRepository.findByUserIdIn(List.of(user.getId())))
				.extracting(DeviceToken::getToken).containsExactly("tok-new");
		verify(authService).isTokenIssuedBeforeLastLogin(user.getId(), kstDate(oldRegistration));
		verify(authService).isTokenIssuedBeforeLastLogin(user.getId(), kstDate(newRegistration));
	}

	@Test
	void S16_3_로그인_조회가_실패해도_보관_기간이_지난_알림과_토큰은_정리한다(CapturedOutput output) {
		moveClockTo(NOW.minusDays(91));
		Notification expired = saveNotification("91일 전");
		moveClockTo(NOW.minusDays(61));
		deviceTokenService.register(user.getId(), "tok-expired");
		moveClockTo(NOW);
		Notification recent = saveNotification("오늘");
		deviceTokenService.register(user.getId(), "tok-new");
		when(authService.isTokenIssuedBeforeLastLogin(eq(user.getId()), any(Date.class)))
				.thenThrow(new IllegalStateException("로그인 상태 조회 실패"));

		assertThat(notificationCleanupService.deleteExpiredNotifications()).isEqualTo(1);

		assertThat(notificationRepository.findById(expired.getId())).isEmpty();
		assertThat(notificationRepository.findById(recent.getId())).isPresent();
		assertThat(deviceTokenRepository.findByUserIdIn(List.of(user.getId())))
				.extracting(DeviceToken::getToken).containsExactly("tok-new");
		assertThat(output.getAll()).containsPattern("(?m)^.*\\bERROR\\b.*로그인이 끊긴 기기 토큰 정리 실패")
				.contains("로그인 상태 조회 실패");
	}

	@Test
	void S23_91일_전_알림을_삭제하고_90일과_89일_전_알림은_유지한다() {
		moveClockTo(NOW.minusDays(91));
		Notification expired = saveNotification("91일 전");
		moveClockTo(NOW.minusDays(90));
		Notification boundary = saveNotification("90일 전");
		moveClockTo(NOW.minusDays(89));
		Notification recent = saveNotification("89일 전");
		moveClockTo(NOW);

		assertThat(notificationCleanupService.deleteExpiredNotifications()).isEqualTo(1);

		assertThat(notificationRepository.findById(expired.getId())).isEmpty();
		assertThat(notificationRepository.findById(boundary.getId())).isPresent();
		assertThat(notificationRepository.findById(recent.getId())).isPresent();
	}

	@Test
	void S23_61일_전_토큰을_삭제하고_60일과_59일_전에_등록한_토큰은_유지한다() {
		moveClockTo(NOW.minusDays(61));
		deviceTokenService.register(user.getId(), "tok-expired");
		deviceTokenService.register(user.getId(), "tok-renewed");
		moveClockTo(NOW.minusDays(60));
		deviceTokenService.register(user.getId(), "tok-boundary");
		moveClockTo(NOW.minusDays(59));
		deviceTokenService.register(user.getId(), "tok-renewed");
		moveClockTo(NOW);

		notificationCleanupService.deleteExpiredNotifications();

		assertThat(deviceTokenRepository.findByUserIdIn(List.of(user.getId())))
				.extracting(DeviceToken::getToken).containsExactlyInAnyOrder("tok-boundary", "tok-renewed");
	}

	@Test
	void 알림_정리가_실패해도_만료된_토큰은_삭제한다() {
		moveClockTo(NOW.minusDays(61));
		deviceTokenService.register(user.getId(), "tok-expired");
		moveClockTo(NOW);
		doThrow(new IllegalStateException("알림 삭제 실패")).when(notificationRepository)
				.deleteCreatedBefore(NOW.minusDays(90));

		notificationCleanupService.deleteExpiredNotifications();

		assertThat(deviceTokenRepository.findByUserIdIn(List.of(user.getId()))).isEmpty();
	}

	@Test
	void 토큰_정리가_실패해도_알림_삭제는_커밋된다() {
		moveClockTo(NOW.minusDays(91));
		Notification expired = saveNotification("91일 전");
		moveClockTo(NOW);
		doThrow(new IllegalStateException("토큰 삭제 실패")).when(deviceTokenRepository)
				.deleteLastRegisteredBefore(NOW.minusDays(60));

		assertThat(notificationCleanupService.deleteExpiredNotifications()).isEqualTo(1);

		assertThat(notificationRepository.findById(expired.getId())).isEmpty();
	}

	private void moveClockTo(LocalDateTime time) {
		clock.advance(Duration.between(clock.instant(), time.atZone(PerformanceStatus.ZONE).toInstant()));
	}

	private Date kstDate(LocalDateTime time) {
		return Date.from(time.toInstant(ZoneOffset.ofHours(9)));
	}

	private Notification saveNotification(String name) {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId("PF-NOTIFICATION-CLEANUP-" + name)
				.name(name)
				.theatre(theatre)
				.build());
		performances.add(performance);
		return notificationRepository.save(new Notification(user, performance, NotificationType.START_REMINDER,
				LocalDateTime.now(clock).toLocalDate().plusDays(1), "공연이 내일 시작해요."));
	}
}
