package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile({"dev", "prod"})
@RequiredArgsConstructor
public class NotificationScheduler {

	private static final LocalTime CATCH_UP_END = LocalTime.of(22, 0);

	private final ReminderGenerator reminderGenerator;
	private final NotificationCleanupService notificationCleanupService;
	private final Clock clock;
	private final TaskScheduler taskScheduler;

	@EventListener(ApplicationReadyEvent.class)
	public void scheduleCatchUpOnStartup() {
		Instant now = clock.instant();
		LocalTime kstTime = LocalTime.ofInstant(now, PerformanceStatus.ZONE);
		if (kstTime.isBefore(ReminderGenerator.DAILY_RUN_TIME) || !kstTime.isBefore(CATCH_UP_END)) {
			return;
		}

		try {
			// 기동 이벤트에서는 예약만 하고, 보충 실행은 10시 작업과 같은 스케줄러에서 처리한다.
			taskScheduler.schedule(() -> {
				log.info("놓친 10시 알림 생성을 보충 실행");
				generateDaily();
			}, now);
		} catch (RuntimeException exception) {
			log.error("알림 생성 보충 작업 예약 실패", exception);
		}
	}

	// 알림 생성 기준 시각(ReminderGenerator.DAILY_RUN_TIME)과 같은 10시에 실행한다.
	@Scheduled(cron = "0 0 10 * * *", zone = "Asia/Seoul")
	public void generateDaily() {
		try {
			reminderGenerator.generate();
		} catch (RuntimeException exception) {
			log.error("일일 공연 알림 작업 실패", exception);
		}
	}

	@Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
	public void cleanupDaily() {
		try {
			notificationCleanupService.deleteExpiredNotifications();
		} catch (RuntimeException exception) {
			log.error("오래된 공연 알림 정리 실패", exception);
		}
	}
}
