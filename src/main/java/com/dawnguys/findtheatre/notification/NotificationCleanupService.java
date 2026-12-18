package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationCleanupService {

	private static final int RETENTION_DAYS = 90;

	private final NotificationRepository notificationRepository;
	private final Clock clock;

	@Transactional
	public int deleteExpiredNotifications() {
		LocalDateTime cutoff = LocalDateTime.now(clock.withZone(PerformanceStatus.ZONE)).minusDays(RETENTION_DAYS);
		return notificationRepository.deleteCreatedBefore(cutoff);
	}
}
