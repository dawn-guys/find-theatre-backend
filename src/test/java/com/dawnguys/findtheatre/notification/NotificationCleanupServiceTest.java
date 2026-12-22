package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
@Transactional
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

	@Autowired
	private NotificationRepository notificationRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	@Test
	void S23_91일_전_알림을_삭제하고_90일과_89일_전_알림은_유지한다() {
		User user = userRepository.save(new User("notification-cleanup@example.com", "encoded"));
		Theatre theatre = theatreRepository.save(Theatre.builder().kopisId("FC-NOTIFICATION-CLEANUP")
				.name("알림 정리 테스트 극장").build());
		moveClockTo(NOW.minusDays(91));
		Notification expired = saveNotification(user, theatre, "91일 전");
		moveClockTo(NOW.minusDays(90));
		Notification boundary = saveNotification(user, theatre, "90일 전");
		moveClockTo(NOW.minusDays(89));
		Notification recent = saveNotification(user, theatre, "89일 전");
		moveClockTo(NOW);

		assertThat(notificationCleanupService.deleteExpiredNotifications()).isEqualTo(1);

		assertThat(notificationRepository.findById(expired.getId())).isEmpty();
		assertThat(notificationRepository.findById(boundary.getId())).isPresent();
		assertThat(notificationRepository.findById(recent.getId())).isPresent();
	}

	private void moveClockTo(LocalDateTime time) {
		clock.advance(Duration.between(clock.instant(), time.atZone(PerformanceStatus.ZONE).toInstant()));
	}

	private Notification saveNotification(User user, Theatre theatre, String name) {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId("PF-NOTIFICATION-CLEANUP-" + name)
				.name(name)
				.theatre(theatre)
				.build());
		return notificationRepository.save(new Notification(user, performance, NotificationType.START_REMINDER,
				LocalDateTime.now(clock).toLocalDate().plusDays(1), "공연이 내일 시작해요."));
	}
}
