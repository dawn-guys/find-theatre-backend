package com.dawnguys.findtheatre.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile({"dev", "prod"})
@RequiredArgsConstructor
public class NotificationScheduler {

	private final ReminderGenerator reminderGenerator;
	private final NotificationCleanupService notificationCleanupService;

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
